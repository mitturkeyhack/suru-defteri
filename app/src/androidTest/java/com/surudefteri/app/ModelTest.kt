package com.surudefteri.app

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.surudefteri.app.count.PhotoCounter
import com.surudefteri.app.count.SheepDetector
import com.surudefteri.app.count.VideoCounter
import com.surudefteri.app.data.Direction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Modelleri sanal telefonda gerçekten çalıştırır.
 * Sonuçlar files/test_rapor.txt dosyasına da yazılır (GitHub'da indirilir).
 */
@RunWith(AndroidJUnit4::class)
class ModelTest {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val testAssets get() = InstrumentationRegistry.getInstrumentation().context.assets

    private fun report(line: String) {
        Log.i("SuruTest", line)
        val dir = app.getExternalFilesDir(null) ?: app.filesDir
        File(dir, "test_rapor.txt").appendText(line + "\n")
    }

    private fun image(name: String) = testAssets.open(name).use { BitmapFactory.decodeStream(it) }

    @Test
    fun tepedenKoyunlariBulur() {
        assumeTrue("Kapı modeli yok", SheepDetector.hasGateModel(app))
        val d = SheepDetector.create(app, accurate = false, includeSimilar = false, inputSize = 640, topView = true)!!
        d.use {
            for ((name, truth) in listOf("tepeden_30.jpg" to 13, "tepeden_70.jpg" to 27)) {
                val n = it.detect(image(name)).size
                report("Kapı modeli · $name: $n koyun (doğrusu $truth)")
                assertTrue("$name: $n / $truth", n >= truth * 0.8 && n <= truth * 1.2 + 1)
            }
        }
    }

    @Test
    fun yandanFotografiSayar() {
        val c = PhotoCounter.create(app)!!
        c.use {
            val r = it.count(image("yandan.jpg"), 1920)
            report("Elde sayım (fotoğraf) · yandan.jpg: ${r.sheep.size} koyun, ${r.tiles} parça, ${r.millis} ms (beklenen ~32)")
            assertTrue("yandan: ${r.sheep.size}", r.sheep.size in 26..38)
        }
    }

    @Test
    fun kapiVideosundaGecenleriSayar() {
        assumeTrue("Kapı modeli yok", SheepDetector.hasGateModel(app))
        val dir = app.getExternalFilesDir(null)
        val video = File(dir, "kapi_test.mp4")
        assumeTrue("Test videosu yüklenmemiş", video.exists())
        val started = System.currentTimeMillis()
        val r = runBlocking {
            VideoCounter.count(app, Uri.fromFile(video), Direction.TOP_TO_BOTTOM, 0.5f, includeSimilar = false, topView = true) {}
        }!!
        report("Kapıda sayım (video, ICAERUS uçuş 12) · sayılan ${r.count}, doğrusu 38 · ${System.currentTimeMillis() - started} ms")
        assertTrue("sayılan ${r.count}", r.count in 34..42)
    }
}
