package com.surudefteri.app.count

import android.content.Context
import android.view.OrientationEventListener
import android.view.Surface
import java.util.concurrent.atomic.AtomicInteger

/**
 * Telefonun gerçek duruşu (ekran döndürme kapalı olsa bile).
 *
 * Uygulama dik ekranda kalırken telefon yatay tutulunca kamera görüntüsü yan yatmış olur;
 * model yan yatmış koyunu iyi tanımaz, kaydedilen video da yan çıkar. Bu sınıf telefonun
 * duruşunu sensörle izler:
 *  - [degrees]: görüntüyü dünyaya göre düz yapmak için saat yönünde döndürme açısı (0/90/180/270)
 *  - [surfaceRotation]: CameraX hedef dönüşü (video ve fotoğraf dosyaları düz kaydedilsin)
 * Telefon yere paralelken (tepeden bakan kapı kamerası) duruş bilinmez; son bilinen değer korunur.
 */
class DeviceOrientation(context: Context) {
    private val deg = AtomicInteger(0)

    val degrees: Int get() = deg.get()

    val surfaceRotation: Int
        get() = when (deg.get()) {
            90 -> Surface.ROTATION_270
            180 -> Surface.ROTATION_180
            270 -> Surface.ROTATION_90
            else -> Surface.ROTATION_0
        }

    private val listener = object : OrientationEventListener(context) {
        override fun onOrientationChanged(orientation: Int) {
            if (orientation == ORIENTATION_UNKNOWN) return
            val current = deg.get()
            // Gecikmeli geçiş: yeni yöne en az 30° yaklaşınca değiştir (titremesin).
            val diff = ((orientation - current + 540) % 360) - 180
            if (kotlin.math.abs(diff) < 60) return
            deg.set(((orientation + 45) / 90 * 90) % 360)
        }
    }

    fun start() {
        if (listener.canDetectOrientation()) listener.enable()
    }

    fun stop() = listener.disable()

    companion object {
        /** Kutuyu, saat yönünde [deg] döndürülmüş görüntüden döndürülmemiş görüntüye geri çevirir (0..1). */
        fun unrotate(b: Box, deg: Int): Box {
            fun p(x: Float, y: Float): Pair<Float, Float> = when (deg) {
                90 -> y to 1f - x
                180 -> 1f - x to 1f - y
                270 -> 1f - y to x
                else -> x to y
            }
            val (x1, y1) = p(b.left, b.top)
            val (x2, y2) = p(b.right, b.bottom)
            return Box(minOf(x1, x2), minOf(y1, y2), maxOf(x1, x2), maxOf(y1, y2), b.score, b.lamb)
        }

        /** Bölgeyi döndürülmemiş görüntüden saat yönünde [deg] döndürülmüş görüntüye taşır. */
        fun rotate(r: SheepDetector.Region, deg: Int): SheepDetector.Region {
            fun p(x: Float, y: Float): Pair<Float, Float> = when (deg) {
                90 -> 1f - y to x
                180 -> 1f - x to 1f - y
                270 -> y to 1f - x
                else -> x to y
            }
            val (x1, y1) = p(r.left, r.top)
            val (x2, y2) = p(r.right, r.bottom)
            return SheepDetector.Region(minOf(x1, x2), minOf(y1, y2), maxOf(x1, x2), maxOf(y1, y2))
        }
    }
}
