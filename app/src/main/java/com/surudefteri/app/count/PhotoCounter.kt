package com.surudefteri.app.count

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.surudefteri.app.CrashLog
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Fotoğraftan koyun sayımı (elde tutarak).
 *
 * 1) Fotoğraf yüksek çözünürlükte (uzun kenar 1920 ya da 2880) üst üste binen 640'lık parçalara bölünür.
 *    Her parça ayrı incelenir, böylece uzaktaki koyunlar da modelde büyük görünür.
 *    Ayrıca tüm kare bir kez daha incelenir (yakındaki büyük koyunlar parçalara sığmayabilir).
 * 2) Model (YOLO11-seg) her koyunun kutusunu değil, şeklini (maskesini) çıkarır.
 *    Yapışık iki koyunun kutuları çok örtüşse bile şekilleri ayrıdır: ikisi de sayılır.
 * 3) Parçaların kenarında kesilen koyunlar atılır (komşu parça onu bütün görür),
 *    aynı koyunun tekrarları şekil örtüşmesiyle elenir.
 * 4) Komşularına göre çok büyük şekiller "belki iki koyun" diye işaretlenir; sayıyı kullanıcı düzeltir.
 */
class PhotoCounter private constructor(
    private val env: OrtEnvironment,
    private val session: OrtSession,
    private val inputName: String,
    private val sheepClasses: IntArray,
    private val lambClasses: IntArray,
    val modelLabel: String,
) : AutoCloseable {

    /** Bulunan koyun. Maske, küçültülmüş görüntünün [GRID] kat küçük ızgarasında tutulur. */
    class Sheep(
        val left: Float, val top: Float, val right: Float, val bottom: Float, // görüntü pikseli (küçültülmüş)
        val score: Float,
        val lamb: Boolean,
        val gx: Int, val gy: Int, val gw: Int, val gh: Int,
        val mask: BooleanArray,
        val area: Int,
        var maybeMore: Boolean = false,
    )

    class Result(
        /** İncelenen (küçültülmüş) görüntü. */
        val image: Bitmap,
        val sheep: List<Sheep>,
        val tiles: Int,
        val millis: Long,
    ) {
        val gridW: Int get() = ceil(image.width / GRID.toFloat()).toInt()
        val gridH: Int get() = ceil(image.height / GRID.toFloat()).toInt()
    }

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    /**
     * @param longSide İncelenecek çözünürlük (uzun kenar). Büyük = uzaktaki koyunlar daha iyi, ama yavaş.
     * @param onProgress 0..1
     */
    fun count(photo: Bitmap, longSide: Int, onProgress: (Float) -> Unit = {}): Result {
        val started = System.currentTimeMillis()
        val scale = min(1f, longSide.toFloat() / max(photo.width, photo.height))
        val image = if (scale < 1f) {
            Bitmap.createScaledBitmap(photo, (photo.width * scale).roundToInt(), (photo.height * scale).roundToInt(), true)
        } else {
            photo.copy(Bitmap.Config.ARGB_8888, false)
        }
        val w = image.width
        val h = image.height

        val step = (TILE * (1 - OVERLAP)).toInt()
        val xs = positions(w, step)
        val ys = positions(h, step)
        val total = xs.size * ys.size + 1
        var done = 0
        val candidates = ArrayList<Sheep>()
        for (y in ys) {
            for (x in xs) {
                val tw = min(TILE, w - x)
                val th = min(TILE, h - y)
                val found = infer(image, Rect(x, y, x + tw, y + th), TILE)
                for (s in found) {
                    // Parçanın iç kenarına değen koyun kesik görünür: komşu parça onu bütün görür.
                    val m = 3f
                    val cut = (s.left - x < m && x > 0) || (s.top - y < m && y > 0) ||
                        (x + tw - s.right < m && x + tw < w) || (y + th - s.bottom < m && y + th < h)
                    if (!cut) candidates += s
                }
                done++
                onProgress(done.toFloat() / total)
            }
        }
        candidates += infer(image, Rect(0, 0, w, h), FULL)
        onProgress(1f)

        val kept = merge(candidates)
        flagLarge(kept)
        return Result(image, kept, total, System.currentTimeMillis() - started)
    }

    private fun positions(len: Int, step: Int): List<Int> {
        if (len <= TILE) return listOf(0)
        val out = ArrayList<Int>()
        var p = 0
        while (p + TILE < len) {
            out += p
            p += step
        }
        out += len - TILE
        return out.distinct()
    }

    /** Görüntünün bir bölgesini modelden geçirir; koyunları tüm görüntü koordinatlarında döner. */
    private fun infer(image: Bitmap, crop: Rect, size: Int): List<Sheep> {
        val cw = crop.width()
        val ch = crop.height()
        val scale = size.toFloat() / max(cw, ch)
        val nw = max(1, (cw * scale).roundToInt())
        val nh = max(1, (ch * scale).roundToInt())
        val tw = ((nw + 31) / 32) * 32
        val th = ((nh + 31) / 32) * 32
        val padX = (tw - nw) / 2
        val padY = (th - nh) / 2

        val input = prepare(image, crop, tw, th, nw, nh, padX, padY)
        OnnxTensor.createTensor(env, input, longArrayOf(1, 3, th.toLong(), tw.toLong())).use { tensor ->
            session.run(mapOf(inputName to tensor)).use { result ->
                val o0 = result[0] as OnnxTensor
                val shape = o0.info.shape
                val channels = shape[1].toInt()
                val n = shape[2].toInt()
                val out = FloatArray(channels * n).also { o0.floatBuffer.get(it) }
                val hasMasks = result.size() > 1
                val protos: FloatArray?
                var mh = 0
                var mw = 0
                if (hasMasks) {
                    val o1 = result[1] as OnnxTensor
                    val ps = o1.info.shape
                    mh = ps[2].toInt(); mw = ps[3].toInt()
                    protos = FloatArray(32 * mh * mw).also { o1.floatBuffer.get(it) }
                } else {
                    protos = null
                }
                val nc = if (hasMasks) channels - 4 - 32 else channels - 4

                // Adaylar
                data class Cand(val i: Int, val score: Float, val lamb: Boolean, val x1: Float, val y1: Float, val x2: Float, val y2: Float)
                val cands = ArrayList<Cand>()
                for (i in 0 until n) {
                    var best = 0f
                    var lamb = false
                    for (c in sheepClasses) if (c < nc) {
                        val s = out[(4 + c) * n + i]; if (s > best) { best = s; lamb = false }
                    }
                    for (c in lambClasses) if (c < nc) {
                        val s = out[(4 + c) * n + i]; if (s > best) { best = s; lamb = true }
                    }
                    if (best < THRESHOLD) continue
                    val cx = out[i]; val cy = out[n + i]; val bw = out[2 * n + i]; val bh = out[3 * n + i]
                    cands += Cand(i, best, lamb, cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2)
                }
                cands.sortByDescending { it.score }
                // Sadece birebir aynı adayları ele (kutu IoU > 0.7); yapışık koyunlar şekille ayrılacak.
                val sel = ArrayList<Cand>()
                for (c in cands) {
                    val dup = sel.any { s ->
                        val ix = max(0f, min(c.x2, s.x2) - max(c.x1, s.x1))
                        val iy = max(0f, min(c.y2, s.y2) - max(c.y1, s.y1))
                        val inter = ix * iy
                        val union = (c.x2 - c.x1) * (c.y2 - c.y1) + (s.x2 - s.x1) * (s.y2 - s.y1) - inter
                        union > 0 && inter / union > 0.7f
                    }
                    if (!dup) sel += c
                    if (sel.size >= 300) break
                }

                val res = ArrayList<Sheep>()
                val coef = FloatArray(32)
                for (c in sel) {
                    // Model girdisinden görüntü koordinatına
                    val left = ((c.x1 - padX) / scale + crop.left).coerceIn(0f, image.width.toFloat())
                    val top = ((c.y1 - padY) / scale + crop.top).coerceIn(0f, image.height.toFloat())
                    val right = ((c.x2 - padX) / scale + crop.left).coerceIn(0f, image.width.toFloat())
                    val bottom = ((c.y2 - padY) / scale + crop.top).coerceIn(0f, image.height.toFloat())
                    if (right - left < 3f || bottom - top < 3f) continue
                    val gx = floor(left / GRID).toInt()
                    val gy = floor(top / GRID).toInt()
                    val gw = max(1, ceil(right / GRID).toInt() - gx)
                    val gh = max(1, ceil(bottom / GRID).toInt() - gy)
                    val mask = BooleanArray(gw * gh)
                    var area = 0
                    if (protos != null) {
                        for (k in 0 until 32) coef[k] = out[(4 + nc + k) * n + c.i]
                        val plane = mh * mw
                        for (yy in 0 until gh) {
                            val iy = (gy + yy + 0.5f) * GRID
                            val uy = (iy - crop.top) * scale + padY
                            val py = (uy * mh / th).toInt()
                            if (py < 0 || py >= mh) continue
                            for (xx in 0 until gw) {
                                val ix = (gx + xx + 0.5f) * GRID
                                if (ix < left || ix > right || iy < top || iy > bottom) continue
                                val ux = (ix - crop.left) * scale + padX
                                val px = (ux * mw / tw).toInt()
                                if (px < 0 || px >= mw) continue
                                var v = 0f
                                val idx = py * mw + px
                                for (k in 0 until 32) v += coef[k] * protos[k * plane + idx]
                                if (v > 0f) { mask[yy * gw + xx] = true; area++ } // sigmoid(v) > 0.5
                            }
                        }
                    } else {
                        // Şekil yoksa kutunun kendisi
                        mask.fill(true); area = gw * gh
                    }
                    if (area < 4) continue
                    res += Sheep(left, top, right, bottom, c.score, c.lamb, gx, gy, gw, gh, mask, area)
                }
                return res
            }
        }
    }

    private fun prepare(src: Bitmap, crop: Rect, tw: Int, th: Int, nw: Int, nh: Int, padX: Int, padY: Int): FloatBuffer {
        val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(android.graphics.Color.rgb(114, 114, 114))
        canvas.drawBitmap(src, crop, Rect(padX, padY, padX + nw, padY + nh), paint)
        val count = tw * th
        val px = IntArray(count)
        bmp.getPixels(px, 0, tw, 0, 0, tw, th)
        bmp.recycle()
        val buf = ByteBuffer.allocateDirect(count * 3 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val inv = 1f / 255f
        for (i in 0 until count) buf.put(i, ((px[i] shr 16) and 0xFF) * inv)
        for (i in 0 until count) buf.put(count + i, ((px[i] shr 8) and 0xFF) * inv)
        for (i in 0 until count) buf.put(2 * count + i, (px[i] and 0xFF) * inv)
        buf.rewind()
        return buf
    }

    override fun close() {
        try { session.close() } catch (_: Throwable) {}
    }

    companion object {
        const val MODEL = "yolo_photo.onnx"
        /** Maske ızgarası: küçültülmüş görüntünün 2 pikseli = 1 hücre. */
        const val GRID = 2
        private const val TILE = 640
        private const val FULL = 960
        private const val OVERLAP = 0.25f
        private const val THRESHOLD = 0.30f

        fun create(context: Context): PhotoCounter? {
            val name = when {
                SheepDetector.hasModel(context, MODEL) -> MODEL
                SheepDetector.hasModel(context, SheepDetector.ACCURATE_MODEL) -> SheepDetector.ACCURATE_MODEL
                else -> return null
            }
            return try {
                val root = try {
                    JSONObject(context.assets.open("yolo_meta.json").bufferedReader().use { it.readText() })
                } catch (e: Exception) {
                    JSONObject("""{"sheep":[18],"similar":[19],"lamb":[],"label":"YOLO11"}""")
                }
                // Fotoğraf modeli kendi sınıflarını taşır (sürüye özel eğitildiyse "koyun"/"kuzu").
                val meta = if (name == MODEL) root.optJSONObject("photo") ?: root else root
                fun ints(key: String): IntArray {
                    val a = meta.optJSONArray(key) ?: return IntArray(0)
                    return IntArray(a.length()) { a.getInt(it) }
                }
                val includeSimilar = com.surudefteri.app.App.instance.prefs.includeSimilar.value
                val sheep = if (includeSimilar) ints("sheep") + ints("similar") else ints("sheep")
                val env = OrtEnvironment.getEnvironment()
                val opts = OrtSession.SessionOptions().apply {
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                    setIntraOpNumThreads(min(4, max(1, Runtime.getRuntime().availableProcessors() - 1)))
                }
                val bytes = context.assets.open(name).use { it.readBytes() }
                val session = env.createSession(bytes, opts)
                PhotoCounter(env, session, session.inputNames.first(), sheep, ints("lamb"), root.optString("label", "YOLO11") + "-seg")
            } catch (e: Throwable) {
                CrashLog.record(context, "Fotoğraf sayıcı başlatılamadı", e)
                null
            }
        }

        private fun overlap(a: Sheep, b: Sheep): Int {
            val x0 = max(a.gx, b.gx); val y0 = max(a.gy, b.gy)
            val x1 = min(a.gx + a.gw, b.gx + b.gw); val y1 = min(a.gy + a.gh, b.gy + b.gh)
            if (x1 <= x0 || y1 <= y0) return 0
            var n = 0
            for (y in y0 until y1) {
                val ra = (y - a.gy) * a.gw - a.gx
                val rb = (y - b.gy) * b.gw - b.gx
                for (x in x0 until x1) if (a.mask[ra + x] && b.mask[rb + x]) n++
            }
            return n
        }

        /** Aynı koyunun tekrarlarını şekil örtüşmesiyle ele. Yapışık ama ayrı koyunlar kalır. */
        fun merge(all: List<Sheep>): MutableList<Sheep> {
            val sorted = all.sortedByDescending { it.score }
            val kept = ArrayList<Sheep>()
            for (s in sorted) {
                val dup = kept.any { k ->
                    val inter = overlap(s, k)
                    inter > 0 && (inter.toFloat() / (s.area + k.area - inter) > 0.5f || inter.toFloat() / min(s.area, k.area) > 0.7f)
                }
                if (!dup) kept += s
            }
            return kept
        }

        /** En yakın 4 komşusunun ortanca boyunun 2.3 katından büyük şekil: belki birden fazla koyun. */
        private fun flagLarge(list: List<Sheep>) {
            if (list.size < 4) return
            for (s in list) {
                val cx = (s.left + s.right) / 2; val cy = (s.top + s.bottom) / 2
                val near = list.filter { it !== s }
                    .sortedBy { hypot((it.left + it.right) / 2 - cx, (it.top + it.bottom) / 2 - cy) }
                    .take(4).map { it.area }.sorted()
                if (near.size < 3) continue
                val median = near[near.size / 2]
                s.maybeMore = s.area > median * 2.3f
            }
        }
    }
}
