package com.surudefteri.app.count

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.Log
import com.surudefteri.app.CrashLog
import org.json.JSONObject
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Telefonda çalışan koyun tanıyıcı: YOLO11 (Ultralytics), ONNX Runtime ile.
 * İnternet gerekmez: modeller uygulamanın içinde gelir.
 *
 * - yolo_fast.onnx  : YOLO11n (hafif, eski telefonlar için)
 * - yolo_accurate.onnx: YOLO11s (daha doğru)
 * Modeller esnek giriş boyutludur; aynı model 640 ya da 960 ile çalıştırılabilir.
 *
 * Asıl hile: görüntünün tamamı yerine sayım çizgisinin çevresindeki şerit modele verilir.
 * Koyunlar böylece modelde 2-3 kat daha büyük görünür, uzaktakiler bile kaçmaz.
 */
class SheepDetector private constructor(
    private val env: OrtEnvironment,
    private val session: OrtSession,
    private val inputName: String,
    private val sheepClasses: IntArray,
    private val lambClasses: IntArray,
    private val inputSize: Int,
    private val scoreThreshold: Float,
    val modelLabel: String,
) : AutoCloseable {

    private var buffer: FloatBuffer? = null
    private var pixels: IntArray? = null
    private var canvasBitmap: Bitmap? = null

    /**
     * Bir karedeki koyunları 0..1 koordinatlarla (tüm kareye göre) döner.
     * @param region İncelenecek bölge (0..1). null ise tüm kare.
     */
    fun detect(source: Bitmap, region: Region? = null): List<Box> {
        val r = region ?: Region.FULL
        val sx = (r.left * source.width).roundToInt().coerceIn(0, source.width - 1)
        val sy = (r.top * source.height).roundToInt().coerceIn(0, source.height - 1)
        val sw = ((r.right - r.left) * source.width).roundToInt().coerceIn(1, source.width - sx)
        val sh = ((r.bottom - r.top) * source.height).roundToInt().coerceIn(1, source.height - sy)

        // Dikdörtgen letterbox: uzun kenar = inputSize, kısa kenar 32'nin katına tamamlanır (gereksiz hesap yok).
        val scale = inputSize.toFloat() / max(sw, sh)
        val nw = max(1, (sw * scale).roundToInt())
        val nh = max(1, (sh * scale).roundToInt())
        val tw = ((nw + 31) / 32) * 32
        val th = ((nh + 31) / 32) * 32
        val padX = (tw - nw) / 2
        val padY = (th - nh) / 2

        val input = prepareInput(source, Rect(sx, sy, sx + sw, sy + sh), tw, th, nw, nh, padX, padY)
        val raw = OnnxTensor.createTensor(env, input, longArrayOf(1, 3, th.toLong(), tw.toLong())).use { tensor ->
            session.run(mapOf(inputName to tensor)).use { result ->
                val out = result[0] as OnnxTensor
                val shape = out.info.shape // [1, 4+nc, N]
                val channels = shape[1].toInt()
                val n = shape[2].toInt()
                val fb = out.floatBuffer
                val arr = FloatArray(fb.remaining())
                fb.get(arr)
                decode(arr, channels, n)
            }
        }

        // Model koordinatlarından tüm karenin 0..1 koordinatlarına.
        val boxes = raw.map { d ->
            fun mapX(x: Float) = ((x - padX) / scale + sx) / source.width
            fun mapY(y: Float) = ((y - padY) / scale + sy) / source.height
            Box(
                mapX(d[0]).coerceIn(0f, 1f), mapY(d[1]).coerceIn(0f, 1f),
                mapX(d[2]).coerceIn(0f, 1f), mapY(d[3]).coerceIn(0f, 1f),
                d[4], lamb = d[5] > 0f,
            )
        }.filter { it.width > 0.008f && it.height > 0.008f && it.width * it.height < 0.8f }
        return suppress(boxes)
    }

    /** Ham çıktı: her aday için [x1,y1,x2,y2,skor,kuzu?] (model piksel koordinatı). */
    private fun decode(out: FloatArray, channels: Int, n: Int): List<FloatArray> {
        val res = ArrayList<FloatArray>()
        for (i in 0 until n) {
            var best = 0f
            var lamb = false
            for (c in sheepClasses) {
                val s = out[(4 + c) * n + i]
                if (s > best) { best = s; lamb = false }
            }
            for (c in lambClasses) {
                val s = out[(4 + c) * n + i]
                if (s > best) { best = s; lamb = true }
            }
            if (best < scoreThreshold) continue
            val cx = out[i]
            val cy = out[n + i]
            val w = out[2 * n + i]
            val h = out[3 * n + i]
            res += floatArrayOf(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, best, if (lamb) 1f else 0f)
        }
        return res
    }

    private fun prepareInput(src: Bitmap, crop: Rect, tw: Int, th: Int, nw: Int, nh: Int, padX: Int, padY: Int): FloatBuffer {
        var canvasBmp = canvasBitmap
        if (canvasBmp == null || canvasBmp.width != tw || canvasBmp.height != th) {
            canvasBmp?.recycle()
            canvasBmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
            canvasBitmap = canvasBmp
        }
        val canvas = Canvas(canvasBmp!!)
        canvas.drawColor(android.graphics.Color.rgb(114, 114, 114))
        canvas.drawBitmap(src, crop, Rect(padX, padY, padX + nw, padY + nh), PAINT)

        val count = tw * th
        var px = pixels
        if (px == null || px.size != count) { px = IntArray(count); pixels = px }
        canvasBmp.getPixels(px, 0, tw, 0, 0, tw, th)

        var buf = buffer
        if (buf == null || buf.capacity() != count * 3) {
            buf = java.nio.ByteBuffer.allocateDirect(count * 3 * 4).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
            buffer = buf
        }
        buf!!.clear()
        val inv = 1f / 255f
        for (i in 0 until count) buf.put(i, ((px[i] shr 16) and 0xFF) * inv)
        for (i in 0 until count) buf.put(count + i, ((px[i] shr 8) and 0xFF) * inv)
        for (i in 0 until count) buf.put(2 * count + i, (px[i] and 0xFF) * inv)
        buf.rewind()
        return buf
    }

    override fun close() {
        try { session.close() } catch (_: Throwable) {}
        canvasBitmap?.recycle()
        canvasBitmap = null
    }

    /** İncelenecek bölge (0..1). */
    data class Region(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        companion object {
            val FULL = Region(0f, 0f, 1f, 1f)

            /** Sayım çizgisinin iki yanında şerit. Koyunların yürüdüğü eksende ±half. */
            fun band(horizontalWalk: Boolean, line: Float, half: Float = 0.32f): Region {
                val a = (line - half).coerceAtLeast(0f)
                val b = (line + half).coerceAtMost(1f)
                return if (horizontalWalk) Region(a, 0f, b, 1f) else Region(0f, a, 1f, b)
            }
        }
    }

    companion object {
        private const val TAG = "Suru/Detector"
        const val FAST_MODEL = "yolo_fast.onnx"
        const val ACCURATE_MODEL = "yolo_accurate.onnx"
        /** Kapı modeli: koyunları tepeden tanır (ICAERUS kuşbakışı koyun veri setiyle eğitildi). */
        const val GATE_MODEL = "yolo_gate.onnx"

        fun hasGateModel(context: Context) = hasModel(context, GATE_MODEL)
        private const val META = "yolo_meta.json"
        private val PAINT = Paint(Paint.FILTER_BITMAP_FLAG)

        fun hasModel(context: Context, name: String): Boolean =
            try { context.assets.open(name).close(); true } catch (e: Exception) { false }

        /** Telefon güçlüyse canlı sayımda da doğru modeli kullan. */
        fun isStrongDevice(context: Context): Boolean {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            return Runtime.getRuntime().availableProcessors() >= 8 && mi.totalMem >= 5L * 1024 * 1024 * 1024
        }

        /**
         * @param accurate true: YOLO11s, false: YOLO11n.
         * @param inputSize Modelin gördüğü en uzun kenar (640 hızlı, 960 hassas).
         * @param includeSimilar true: model koyunu nadiren "inek" sanabilir; onları da koyun say.
         */
        fun create(
            context: Context,
            accurate: Boolean,
            includeSimilar: Boolean,
            inputSize: Int = if (accurate) 960 else 640,
            scoreThreshold: Float = if (accurate) 0.22f else 0.28f,
            /** true: tepeden bakan kamera, kapı modeli kullanılır (varsa). */
            topView: Boolean = false,
        ): SheepDetector? {
            if (topView && hasGateModel(context)) return createGate(context, inputSize)
            // Hassas: ayrı hassas model yoksa fotoğraf modeli (YOLO11s-seg) dedektör olarak da kullanılır.
            val model = when {
                accurate && hasModel(context, ACCURATE_MODEL) -> ACCURATE_MODEL
                accurate && hasModel(context, PhotoCounter.MODEL) -> PhotoCounter.MODEL
                else -> FAST_MODEL
            }
            if (!hasModel(context, model)) {
                Log.e(TAG, "Model bulunamadı: $model")
                return null
            }
            return try {
                val root = try {
                    JSONObject(context.assets.open(META).bufferedReader().use { it.readText() })
                } catch (e: Exception) {
                    JSONObject("""{"sheep":[18],"similar":[19],"lamb":[],"label":"YOLO11"}""")
                }
                val meta = if (model == PhotoCounter.MODEL) root.optJSONObject("photo") ?: root else root
                fun ints(key: String): IntArray {
                    val a = meta.optJSONArray(key) ?: return IntArray(0)
                    return IntArray(a.length()) { a.getInt(it) }
                }
                val sheep = if (includeSimilar) ints("sheep") + ints("similar") else ints("sheep")
                val env = OrtEnvironment.getEnvironment()
                val opts = OrtSession.SessionOptions().apply {
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                    setIntraOpNumThreads(min(4, max(1, Runtime.getRuntime().availableProcessors() - 1)))
                }
                val bytes = context.assets.open(model).use { it.readBytes() }
                val session = env.createSession(bytes, opts)
                val name = session.inputNames.first()
                val label = root.optString("label", "YOLO11") + if (model == FAST_MODEL) " · hızlı" else " · hassas"
                SheepDetector(env, session, name, sheep, ints("lamb"), inputSize, scoreThreshold, label)
            } catch (e: Throwable) {
                // Error'lar da (yerel kütüphane yüklenemedi, bellek yetmedi) yakalanır: uygulama çökmesin.
                Log.e(TAG, "Tanıyıcı başlatılamadı", e)
                CrashLog.record(context, "Tanıyıcı başlatılamadı", e)
                null
            }
        }

        private fun createGate(context: Context, inputSize: Int): SheepDetector? = try {
            val meta = try {
                JSONObject(context.assets.open(META).bufferedReader().use { it.readText() }).optJSONObject("gate")
            } catch (e: Exception) { null } ?: JSONObject("""{"sheep":[0],"lamb":[]}""")
            fun ints(key: String): IntArray {
                val a = meta.optJSONArray(key) ?: return IntArray(0)
                return IntArray(a.length()) { a.getInt(it) }
            }
            val env = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                setIntraOpNumThreads(min(4, max(1, Runtime.getRuntime().availableProcessors() - 1)))
            }
            val bytes = context.assets.open(GATE_MODEL).use { it.readBytes() }
            val session = env.createSession(bytes, opts)
            SheepDetector(env, session, session.inputNames.first(), ints("sheep").let { if (it.isEmpty()) intArrayOf(0) else it }, ints("lamb"),
                inputSize, 0.3f, "Kapı modeli · tepeden")
        } catch (e: Throwable) {
            Log.e(TAG, "Kapı modeli başlatılamadı", e)
            CrashLog.record(context, "Kapı modeli başlatılamadı", e)
            null
        }

        /**
         * Çakışan kutuları teke indir. İki kural:
         *  - Çok örtüşen kutular (IoU > 0.45) aynı koyundur.
         *  - Küçük kutu büyük kutunun neredeyse tamamen içindeyse aynı koyunun parçasıdır
         *    (hazır modelde görülen "kutu içinde kutu" hatası).
         */
        fun suppress(boxes: List<Box>): List<Box> {
            val sorted = boxes.sortedByDescending { it.score }
            val kept = mutableListOf<Box>()
            for (b in sorted) {
                val dup = kept.any { k ->
                    val inter = k.intersection(b)
                    val smaller = min(k.width * k.height, b.width * b.height)
                    k.iou(b) > 0.45f || (smaller > 0f && inter / smaller > 0.8f)
                }
                if (!dup) kept += b
            }
            return kept
        }
    }
}
