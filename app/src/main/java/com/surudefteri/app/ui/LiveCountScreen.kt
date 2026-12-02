package com.surudefteri.app.ui

import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.surudefteri.app.App
import com.surudefteri.app.CrashLog
import com.surudefteri.app.count.CountSession
import com.surudefteri.app.count.DeviceOrientation
import com.surudefteri.app.count.LineCounter
import com.surudefteri.app.count.Moment
import com.surudefteri.app.count.SessionResult
import com.surudefteri.app.count.SheepDetector
import com.surudefteri.app.count.TrackView
import com.surudefteri.app.data.Direction
import com.surudefteri.app.ui.theme.Night
import com.surudefteri.app.ui.theme.NightCard
import com.surudefteri.app.ui.theme.Wheat
import com.surudefteri.app.ui.theme.WheatInk
import kotlinx.coroutines.delay
import java.util.Collections
import java.util.concurrent.Executors

/** Canlı kamera ile sayım: telefon sabit durur, koyunlar çizgiyi geçtikçe sayılır. */
@Composable
fun LiveCountScreen(expected: Int, onBack: () -> Unit, onFinished: () -> Unit, onSetup: () -> Unit) {
    CameraPermissionGate { LiveCountContent(expected, onBack, onFinished, onSetup) }
}

private val TextDim = Color(0xFFA9B3AC)

@Composable
private fun LiveCountContent(expected: Int, onBack: () -> Unit, onFinished: () -> Unit, onSetup: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val app = App.instance
    val savedDirection by app.prefs.direction.collectAsStateWithLifecycle()
    val includeSimilar by app.prefs.includeSimilar.collectAsStateWithLifecycle()
    val topView by app.prefs.topView.collectAsStateWithLifecycle()
    val hasGate = remember { SheepDetector.hasGateModel(context) }
    var trails by remember { mutableStateOf<Map<Int, List<Offset>>>(emptyMap()) }

    var direction by remember { mutableStateOf(savedDirection) }
    var linePosition by remember { mutableFloatStateOf(0.5f) }
    var count by remember { mutableIntStateOf(0) }
    var lambs by remember { mutableIntStateOf(0) }
    var returned by remember { mutableIntStateOf(0) }
    var tracks by remember { mutableStateOf<List<TrackView>>(emptyList()) }
    var aspect by remember { mutableFloatStateOf(3f / 4f) }
    var fps by remember { mutableFloatStateOf(0f) }
    var error by remember { mutableStateOf<String?>(null) }
    var paused by remember { mutableStateOf(false) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var modelLabel by remember { mutableStateOf("") }
    val startedAt = remember { System.currentTimeMillis() }
    val moments = remember { Collections.synchronizedList(ArrayList<Moment>()) }
    var uncertain by remember { mutableIntStateOf(0) }

    // Sayaç, yön değişince sıfırdan kurulur.
    val counter = remember(direction, topView) { LineCounter(direction.horizontal, direction.forward, linePosition) }
    counter.linePosition = linePosition
    val pausedRef = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    pausedRef.set(paused)
    val lineRef = remember { java.util.concurrent.atomic.AtomicReference(0.5f) }
    lineRef.set(linePosition)

    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FIT_CENTER } }

    val orientation = remember { DeviceOrientation(context) }
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        CountSession.clearMoments(context)
        orientation.start()
        onDispose {
            view.keepScreenOn = false
            orientation.stop()
        }
    }

    LaunchedEffect(paused) {
        while (!paused) {
            delay(1000)
            elapsed += 1000
        }
    }

    DisposableEffect(direction, includeSimilar, topView) {
        val executor = Executors.newSingleThreadExecutor()
        val accurate = SheepDetector.isStrongDevice(context)
        // Tepeden koyunlar büyük görünür: zayıf telefonda daha küçük görüntüyle hız kazanılır
        // (doğru sayım için saniyede en az 3-4 kare gerekir).
        val inputSize = if (topView && !accurate) 480 else 640
        val detector = SheepDetector.create(
            context, accurate = accurate, includeSimilar = includeSimilar, inputSize = inputSize, topView = topView,
        )
        // Koyunların arkasındaki iz: takip numarası -> son konumlar
        val trailMap = HashMap<Int, ArrayDeque<Offset>>()
        val lastSeen = HashMap<Int, Int>()
        var frameNo = 0
        if (detector == null) error = "Koyun tanıma modeli yüklenemedi." else modelLabel = detector.modelLabel
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var lastFrame = 0L
        var reported = false

        providerFuture.addListener({
            val p = providerFuture.get()
            provider = p
            val selector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .build()
            val preview = Preview.Builder().setResolutionSelector(selector).build()
                .also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(selector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
            if (detector != null) {
                analysis.setAnalyzer(executor) { proxy ->
                    try {
                        if (pausedRef.get()) return@setAnalyzer
                        val rotation = proxy.imageInfo.rotationDegrees
                        val bitmap = rotate(proxy.toBitmap(), rotation)
                        val now = SystemClock.uptimeMillis()
                        // Sadece çizginin çevresindeki şerit incelenir: koyunlar modelde büyük görünür.
                        val region = SheepDetector.Region.band(direction.horizontal, lineRef.get())
                        // Telefon yatay tutulduysa (ekran dik kalsa da) görüntüyü düzelt; kapı kamerası
                        // tepeden baktığı için orada gerek yok (kapı modeli her yönü tanır).
                        val displayDeg = when (view.display?.rotation) {
                            android.view.Surface.ROTATION_90 -> 270
                            android.view.Surface.ROTATION_180 -> 180
                            android.view.Surface.ROTATION_270 -> 90
                            else -> 0
                        }
                        val extra = if (topView) 0 else (orientation.degrees - displayDeg + 360) % 360
                        val boxes = if (extra == 0) {
                            detector.detect(bitmap, region)
                        } else {
                            val upright = rotate(bitmap, extra)
                            detector.detect(upright, DeviceOrientation.rotate(region, extra))
                                .map { DeviceOrientation.unrotate(it, extra) }
                                .also { if (upright !== bitmap) upright.recycle() }
                        }
                        val result = counter.update(boxes)
                        frameNo++
                        for (t in result) {
                            val q = trailMap.getOrPut(t.id) { ArrayDeque() }
                            q.addLast(Offset(t.box.cx, t.box.cy))
                            if (q.size > 18) q.removeFirst()
                            lastSeen[t.id] = frameNo
                        }
                        lastSeen.entries.removeAll { (id, f) ->
                            (frameNo - f > 12).also { if (it) trailMap.remove(id) }
                        }
                        val trailSnap = result.associate { it.id to (trailMap[it.id]?.toList() ?: emptyList()) }
                        for (e in counter.drainEvents()) {
                            if (!e.uncertain) continue
                            CountSession.saveMoment(context, bitmap, e, moments.size, System.currentTimeMillis() - startedAt)
                                ?.let { moments += it }
                        }
                        val a = bitmap.width.toFloat() / bitmap.height
                        val f = if (lastFrame > 0) 1000f / (now - lastFrame).coerceAtLeast(1) else 0f
                        lastFrame = now
                        val c = counter.count
                        val l = counter.lambs
                        val r = counter.returned
                        val u = moments.size
                        ContextCompat.getMainExecutor(context).execute {
                            tracks = result
                            trails = trailSnap
                            count = c
                            lambs = l
                            returned = r
                            uncertain = u
                            aspect = a
                            fps = if (fps == 0f) f else fps * 0.8f + f * 0.2f
                        }
                    } catch (e: Throwable) {
                        if (!reported) {
                            reported = true
                            CrashLog.record(context, "Canlı sayım kare hatası", e)
                        }
                    } finally {
                        proxy.close()
                    }
                }
            }
            try {
                p.unbindAll()
                p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            } catch (e: Throwable) {
                CrashLog.record(context, "Kamera açılamadı", e)
                error = "Kamera açılamadı."
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            provider?.unbindAll()
            executor.execute { detector?.close() }
            executor.shutdown()
        }
    }

    fun finish() {
        paused = true
        CountSession.start(
            SessionResult(
                counted = counter.count,
                lambs = counter.lambs,
                returned = counter.returned,
                expected = expected,
                method = "canli",
                startedAt = startedAt,
                durationMs = elapsed,
                moments = synchronized(moments) { moments.toList() },
                modelLabel = modelLabel,
            )
        )
        onFinished()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Night),
    ) {
        // Kamera + çizim
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .aspectRatio(aspect)
                    .pointerInput(direction) {
                        detectDragGestures { change, _ ->
                            val p = if (direction.horizontal) change.position.x / size.width else change.position.y / size.height
                            linePosition = p.coerceIn(0.15f, 0.85f)
                        }
                    },
            ) {
                AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                CountOverlay(tracks, direction, linePosition, Modifier.fillMaxSize(), trails)
            }
            error?.let {
                Text(it, color = Color.White, modifier = Modifier.align(Alignment.Center))
            }

            // Üst çubuk: kapat, kayıt süresi, yön
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(onClick = onBack, color = Night.copy(alpha = 0.8f), shape = RoundedCornerShape(12.dp), modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, contentDescription = "Sayımı kapat", tint = Color.White)
                    }
                }
                Spacer(Modifier.size(8.dp))
                Surface(onClick = onSetup, color = Night.copy(alpha = 0.8f), shape = RoundedCornerShape(12.dp), modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("?", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier
                        .background(Night.copy(alpha = 0.8f), RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(10.dp).background(if (paused) TextDim else Color(0xFFE5484D), CircleShape))
                    Text(
                        (if (paused) "Duraklatıldı · " else "Kayıt · ") + formatElapsed(elapsed),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            // Yön ve ipucu
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = {
                        val all = Direction.entries
                        direction = all[(all.indexOf(direction) + 1) % all.size]
                        app.prefs.setDirection(direction)
                        count = 0; lambs = 0; returned = 0
                    },
                    color = Night.copy(alpha = 0.8f),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SwapVert, contentDescription = null, tint = Wheat, modifier = Modifier.size(18.dp))
                        Text(" Giriş: ${direction.label}", color = Color.White, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                Surface(
                    onClick = {
                        app.prefs.setTopView(!topView)
                        count = 0; lambs = 0; returned = 0
                    },
                    color = Night.copy(alpha = 0.8f),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        "Kamera: " + if (topView) "Tepeden" else "Yandan",
                        color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
            Text(
                if (topView && !hasGate) "Kapı modeli bu sürümde yok: yandan modeli kullanılıyor" else "Çizgiyi sürükle",
                color = WheatInk,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 64.dp)
                    .background(Wheat, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }

        // Alt panel
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("Giren", color = TextDim, fontSize = 13.sp)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("$count", fontSize = 64.sp, fontWeight = FontWeight.Bold, color = Color.White, lineHeight = 64.sp)
                        if (expected > 0) {
                            Text(" / $expected", fontSize = 26.sp, color = Color(0xFF8C968F), modifier = Modifier.padding(bottom = 8.dp))
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (expected > 0) {
                        Text("${(expected - count).coerceAtLeast(0)} kaldı", color = Color(0xFFF2B866), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallDark("−1") { counter.adjust(-1); count = counter.count }
                        SmallDark("+1") { counter.adjust(+1); count = counter.count }
                    }
                }
            }
            if (expected > 0) {
                LinearProgressIndicator(
                    progress = { (count.toFloat() / expected).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50)),
                    color = Wheat,
                    trackColor = Color(0xFF2A332D),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Koyun", "${(count - lambs).coerceAtLeast(0)}", Modifier.weight(1f))
                StatTile("Kuzu", "$lambs", Modifier.weight(1f))
                StatTile("Geri dönen", "$returned", Modifier.weight(1f))
            }
            Text(
                "$modelLabel · ${"%.0f".format(fps)} kare/sn" + if (uncertain > 0) " · $uncertain belirsiz an" else "",
                color = TextDim,
                fontSize = 12.sp,
            )
            if (fps in 0.5f..3.2f && !paused) {
                Text(
                    "Telefon yavaş işliyor: koyunları yavaş geçir, yoksa bazıları kaçabilir.",
                    color = Color(0xFFF2B866),
                    fontSize = 12.sp,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    onClick = { paused = !paused },
                    color = NightCard,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .border(1.dp, Color(0xFF3A453E), RoundedCornerShape(16.dp)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(if (paused) "Devam et" else "Duraklat", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Surface(
                    onClick = { finish() },
                    color = Wheat,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Sayımı bitir", color = WheatInk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    Column(
        modifier
            .background(NightCard, RoundedCornerShape(14.dp))
            .padding(12.dp),
    ) {
        Text(label, color = TextDim, fontSize = 12.sp)
        Text(value, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SmallDark(label: String, onClick: () -> Unit) {
    Surface(onClick = onClick, color = NightCard, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(width = 52.dp, height = 44.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

fun formatElapsed(ms: Long): String {
    val s = ms / 1000
    return "%02d:%02d".format(s / 60, s % 60)
}

private fun rotate(src: Bitmap, degrees: Int): Bitmap {
    if (degrees == 0) return src
    val m = Matrix().apply { postRotate(degrees.toFloat()) }
    return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
}
