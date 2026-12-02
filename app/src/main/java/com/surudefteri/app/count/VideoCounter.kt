package com.surudefteri.app.count

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.surudefteri.app.CrashLog
import com.surudefteri.app.data.Direction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.max

/**
 * Çekilmiş bir videodan sayım. Canlıdan daha doğrudur: hassas model (YOLO11s, 960) kullanılır ve
 * saniyede 8 kare incelenir (telefon yetişmek zorunda değil).
 */
object VideoCounter {

    data class Progress(
        val percent: Int,
        val count: Int,
        val frame: Bitmap?,
        val tracks: List<TrackView>,
    )

    data class Result(
        val count: Int,
        val seen: Int,
        val durationMs: Long,
        val lambs: Int,
        val returned: Int,
        val moments: List<Moment>,
        val modelLabel: String,
    )

    suspend fun count(
        context: Context,
        uri: Uri,
        direction: Direction,
        linePosition: Float,
        includeSimilar: Boolean,
        topView: Boolean = false,
        onProgress: (Progress) -> Unit,
    ): Result? = withContext(Dispatchers.Default) {
        val detector = SheepDetector.create(
            context, accurate = !topView, includeSimilar = includeSimilar,
            inputSize = if (topView) 640 else 960, topView = topView,
        )
            ?: return@withContext null
        CountSession.clearMoments(context)
        val moments = ArrayList<Moment>()
        val counter = LineCounter(direction.horizontal, direction.forward, linePosition)
        val stepMs = 125L // saniyede 8 kare
        val region = SheepDetector.Region.band(direction.horizontal, linePosition)
        val ctx = coroutineContext
        var lastPercent = -1

        fun process(frame: Bitmap, t: Long, durationMs: Long) {
            ctx.ensureActive()
            val small = scaleDown(frame, MAX_SIDE)
            val boxes = detector.detect(small, region)
            val tracks = counter.update(boxes)
            for (e in counter.drainEvents()) {
                if (!e.uncertain) continue
                CountSession.saveMoment(context, small, e, moments.size, t)?.let { moments += it }
            }
            val percent = if (durationMs > 0) ((t * 100) / durationMs).toInt().coerceIn(0, 99) else 0
            if (percent != lastPercent) {
                lastPercent = percent
                onProgress(Progress(percent, counter.count, small, tracks))
            } else if (small !== frame) {
                small.recycle()
            }
            if (small !== frame) frame.recycle()
        }

        try {
            // 1) Sıralı çözme: her kare doğru ve hızlı gelir.
            var durationMs = 0L
            val sequentialOk = try {
                val reader = VideoFrameReader(context, uri)
                reader.forEachFrame(stepMs, MAX_SIDE) { frame, t ->
                    durationMs = reader.durationMs
                    process(frame, t, reader.durationMs)
                    true
                }
                durationMs = max(durationMs, reader.durationMs)
                true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                android.util.Log.w("Suru/Video", "Sıralı video çözme olmadı, yedek yönteme geçildi", e)
                false
            }

            // 2) Yedek: zamana göre kare isteme (eski yöntem).
            if (!sequentialOk) {
                counter.reset()
                moments.clear()
                lastPercent = -1
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    if (durationMs <= 0) return@withContext null
                    var t = 0L
                    while (t <= durationMs) {
                        val frame = grab(retriever, t)
                        if (frame != null) process(frame, t, durationMs)
                        t += stepMs
                    }
                } finally {
                    try { retriever.release() } catch (_: Exception) {}
                }
            }
            onProgress(Progress(100, counter.count, null, emptyList()))
            Result(counter.count, counter.seen, durationMs, counter.lambs, counter.returned, moments, detector.modelLabel)
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            CrashLog.record(context, "Videodan sayım hatası", e)
            null
        } finally {
            detector.close()
        }
    }

    /**
     * Kareyi doğrudan küçültülmüş olarak alır. 4K videoda tam boy kare ~33 MB tutar ve
     * art arda alınınca belleği bitirir; küçük alınca hem hızlı hem güvenli.
     */
    private fun grab(r: MediaMetadataRetriever, timeMs: Long): Bitmap? =
        try {
            if (Build.VERSION.SDK_INT >= 27) {
                r.getScaledFrameAtTime(timeMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST, MAX_SIDE, MAX_SIDE)
            } else {
                r.getFrameAtTime(timeMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
            }
        } catch (e: Exception) {
            null
        }

    private const val MAX_SIDE = 1280

    private fun scaleDown(src: Bitmap, maxSide: Int): Bitmap {
        val longest = max(src.width, src.height)
        if (longest <= maxSide) return src
        val scale = maxSide.toFloat() / longest
        return Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true)
    }
}
