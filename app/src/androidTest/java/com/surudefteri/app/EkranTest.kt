package com.surudefteri.app

import android.Manifest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.uiautomator.UiDevice
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Uygulamayı sanal telefonda açıp ekranları gezer, her ekranın görüntüsünü alır.
 * Görüntüler files/ekran/ klasörüne yazılır (GitHub'da indirilir).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class EkranTest {
    @get:Rule(order = 0)
    val izin: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.CAMERA)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private val device get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    private fun shot(name: String) {
        compose.waitForIdle()
        Thread.sleep(800)
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(app.filesDir, "ekran").apply { mkdirs() }
        device.takeScreenshot(File(dir, "$name.png"))
    }

    private fun waitText(text: String, ms: Long = 15_000) {
        compose.waitUntilAtLeastOneExists(hasText(text, substring = true), ms)
    }

    private fun back() {
        device.pressBack()
        compose.waitForIdle()
    }

    @Test
    fun ekranlariGez() {
        try {
            gez()
        } catch (e: Throwable) {
            shot("99_hata")
            throw e
        }
    }

    private fun gez() {
        waitText("Sürü Defteri")
        shot("01_ana_ekran")

        // Elde say
        compose.onNodeWithText("Elde say").performClick()
        waitText("Fotoğrafla say")
        Thread.sleep(2500) // kamera açılsın
        shot("02_elde_say_kamera")
        back()
        waitText("Kapıda say")

        // Kapıda say: ilk sefer kurulum ekranı
        compose.onNodeWithText("Kapıda say").performClick()
        waitText("Kameraya geç")
        shot("03_kapi_kurulum")
        compose.onNodeWithText("Kameraya geç").performScrollTo().performClick()
        Thread.sleep(3000)
        shot("04a_kapida_say_acilis")
        waitText("Sayımı bitir", 30_000)
        Thread.sleep(5000) // model çalışsın, kare/sn görünsün
        shot("04_kapida_say_canli")
        compose.onNodeWithText("Sayımı bitir").performClick()
        waitText("Sayım bitti")
        shot("05_sonuc")
        compose.onNodeWithText("Kaydet").performScrollTo().performClick()
        waitText("SON SAYIMLAR")
        shot("06_ana_ekran_kayitli")

        // Veri topla
        compose.onNodeWithText("Veri topla").performClick()
        waitText("Kaydı başlat")
        Thread.sleep(2000)
        shot("07_veri_topla")
        back()
        waitText("Videodan say")

        // Videodan say
        compose.onNodeWithText("Videodan say").performClick()
        Thread.sleep(1500)
        shot("08_videodan_say")
    }
}
