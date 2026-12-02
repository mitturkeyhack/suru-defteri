package com.surudefteri.app.count

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlin.math.ceil
import kotlin.math.max

/**
 * Videoyu baştan sona sırayla çözer ve belirli aralıklarla kare verir.
 *
 * "Şu saniyedeki kareyi ver" (MediaMetadataRetriever) her istekte en yakın anahtar kareden
 * yeniden çözmek zorunda: hem yavaş hem de bazı telefonlarda/videolarda yanlış (eski) kare döner.
 * Sıralı çözmede her kare bir kez ve doğru sırayla gelir.
 */
class VideoFrameReader(private val context: Context, private val uri: Uri) {

    /** Videonun süresi (ms); bilinmiyorsa 0. */
    var durationMs: Long = 0
        private set

    /**
     * @param stepMs Kaç milisaniyede bir kare istendiği (ör. 125 = saniyede 8 kare).
     * @param maxSide Karenin uzun kenarı en fazla bu kadar olur (küçültülerek alınır, bellek dostu).
     * @param onFrame (kare, zaman ms). false dönerse durur. Kare bitmap'i çağıran yönetir.
     */
    fun forEachFrame(stepMs: Long, maxSide: Int, onFrame: (Bitmap, Long) -> Boolean) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    track = i; format = f; break
                }
            }
            if (track < 0 || format == null) throw IllegalStateException("Videoda görüntü yok")
            extractor.selectTrack(track)
            durationMs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) / 1000 else 0
            val rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0

            val mime = format.getString(MediaFormat.KEY_MIME)!!
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(format, null, null, 0)
            c.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var nextMs = 0L
            var stop = false
            while (!stop) {
                if (!inputDone) {
                    val inIndex = c.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buf = c.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0) {
                            c.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            c.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = c.dequeueOutputBuffer(info, 10_000)
                if (outIndex >= 0) {
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    val ms = info.presentationTimeUs / 1000
                    if (info.size > 0 && ms >= nextMs) {
                        val image = c.getOutputImage(outIndex)
                        if (image != null) {
                            val bmp = try { toBitmap(image, maxSide) } finally { image.close() }
                            val frame = if (rotation != 0) rotate(bmp, rotation) else bmp
                            nextMs = ms + stepMs
                            if (!onFrame(frame, ms)) stop = true
                        }
                    }
                    c.releaseOutputBuffer(outIndex, false)
                    if (eos) break
                }
            }
        } finally {
            try { codec?.stop() } catch (_: Throwable) {}
            try { codec?.release() } catch (_: Throwable) {}
            extractor.release()
        }
    }

    private fun rotate(src: Bitmap, deg: Int): Bitmap {
        val m = Matrix().apply { postRotate(deg.toFloat()) }
        val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        if (out !== src) src.recycle()
        return out
    }

    companion object {
        /**
         * YUV_420_888 görüntüyü doğrudan küçülterek RGB bitmap'e çevirir (tam boy kopya yapmadan).
         */
        fun toBitmap(image: Image, maxSide: Int): Bitmap {
            val crop = image.cropRect
            val w = crop.width()
            val h = crop.height()
            val step = max(1, ceil(max(w, h).toFloat() / maxSide).toInt())
            val ow = w / step
            val oh = h / step
            val yP = image.planes[0]; val uP = image.planes[1]; val vP = image.planes[2]
            val yB = yP.buffer; val uB = uP.buffer; val vB = vP.buffer
            val yRow = yP.rowStride; val yPix = yP.pixelStride
            val uRow = uP.rowStride; val uPix = uP.pixelStride
            val vRow = vP.rowStride; val vPix = vP.pixelStride
            val out = IntArray(ow * oh)
            for (oy in 0 until oh) {
                val y = crop.top + oy * step
                val cy = y / 2
                for (ox in 0 until ow) {
                    val x = crop.left + ox * step
                    val cx = x / 2
                    val yy = (yB.get(y * yRow + x * yPix).toInt() and 0xFF) - 16
                    val u = (uB.get(cy * uRow + cx * uPix).toInt() and 0xFF) - 128
                    val v = (vB.get(cy * vRow + cx * vPix).toInt() and 0xFF) - 128
                    val yc = 1.164f * (if (yy < 0) 0 else yy)
                    val r = (yc + 1.596f * v).toInt().coerceIn(0, 255)
                    val g = (yc - 0.392f * u - 0.813f * v).toInt().coerceIn(0, 255)
                    val b = (yc + 2.017f * u).toInt().coerceIn(0, 255)
                    out[oy * ow + ox] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            return Bitmap.createBitmap(out, ow, oh, Bitmap.Config.ARGB_8888)
        }
    }
}
