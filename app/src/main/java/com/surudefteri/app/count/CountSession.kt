package com.surudefteri.app.count

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/** Bitmiş bir sayımın sonucu: sonuç ve hata kontrolü ekranları bunu kullanır. */
data class SessionResult(
    val counted: Int,
    val lambs: Int,
    val returned: Int,
    val expected: Int,
    /** "canli", "video" */
    val method: String,
    val startedAt: Long,
    val durationMs: Long,
    val moments: List<Moment>,
    val modelLabel: String,
)

/** Emin olunamayan bir an: karesi kaydedilir, kullanıcı doğrusunu seçer. */
data class Moment(
    val id: Int,
    val modelDelta: Int,
    val reason: String,
    /** Kutusu çizilmiş kare (ekranda gösterilir). */
    val imagePath: String,
    /** Ham kare (eğitim verisine eklenir). */
    val rawPath: String,
    val atMs: Long,
)

object CountSession {
    var result by mutableStateOf<SessionResult?>(null)

    /** Hata kontrolünde kullanıcının cevapları: an id -> gerçekte geçen koyun sayısı. */
    val answers = mutableStateMapOf<Int, Int>()

    fun start(result: SessionResult) {
        answers.clear()
        this.result = result
    }

    /** Kullanıcı düzeltmeleri uygulanmış toplam. */
    fun correctedCount(): Int {
        val r = result ?: return 0
        var total = r.counted
        for (m in r.moments) {
            val a = answers[m.id] ?: continue
            total += a - m.modelDelta
        }
        return total.coerceAtLeast(0)
    }

    private const val MAX_MOMENTS = 40

    /**
     * Belirsiz anın karesini kaydeder. Analiz iş parçacığında çağrılır.
     * @return kaydedildiyse an, sınır dolduysa null.
     */
    fun saveMoment(context: Context, frame: Bitmap, event: CountEvent, index: Int, atMs: Long): Moment? {
        if (index >= MAX_MOMENTS) return null
        return try {
            val dir = File(context.cacheDir, "anlar").apply { mkdirs() }
            val small = scaled(frame, 960)
            val raw = File(dir, "ham_$index.jpg")
            FileOutputStream(raw).use { small.compress(Bitmap.CompressFormat.JPEG, 88, it) }

            val drawn = small.copy(Bitmap.Config.ARGB_8888, true)
            val c = Canvas(drawn)
            val p = Paint().apply {
                style = Paint.Style.STROKE
                strokeWidth = max(4f, drawn.width / 160f)
                color = android.graphics.Color.rgb(0xE0, 0x8A, 0x1E)
                isAntiAlias = true
            }
            val b = event.box
            c.drawRect(RectF(b.left * drawn.width, b.top * drawn.height, b.right * drawn.width, b.bottom * drawn.height), p)
            val shown = File(dir, "an_$index.jpg")
            FileOutputStream(shown).use { drawn.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            drawn.recycle()
            if (small !== frame) small.recycle()
            Moment(index, event.modelDelta, event.reason, shown.absolutePath, raw.absolutePath, atMs)
        } catch (e: Throwable) {
            null
        }
    }

    /** Yeni sayım başlarken eski anların karelerini sil. */
    fun clearMoments(context: Context) {
        File(context.cacheDir, "anlar").listFiles()?.forEach { it.delete() }
    }

    /** Kullanıcının düzelttiği kareyi eğitim klasörüne ekler (sonra modeli eğitmek için). */
    fun addToTraining(context: Context, moment: Moment, actual: Int) {
        try {
            val dir = trainingDir(context)
            val name = "an_${System.currentTimeMillis()}_model${moment.modelDelta}_gercek$actual.jpg"
            File(moment.rawPath).copyTo(File(dir, name), overwrite = true)
        } catch (_: Throwable) {
        }
    }

    fun trainingDir(context: Context): File = File(context.filesDir, "egitim").apply { mkdirs() }

    private fun scaled(src: Bitmap, maxSide: Int): Bitmap {
        val longest = max(src.width, src.height)
        if (longest <= maxSide) return src
        val s = maxSide.toFloat() / longest
        return Bitmap.createScaledBitmap(src, (src.width * s).toInt(), (src.height * s).toInt(), true)
    }
}
