package com.surudefteri.app.ui

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.surudefteri.app.App
import com.surudefteri.app.CrashLog
import com.surudefteri.app.count.CountSession
import com.surudefteri.app.count.DeviceOrientation
import com.surudefteri.app.count.PhotoCounter
import com.surudefteri.app.count.SheepDetector
import com.surudefteri.app.data.CountRecord
import com.surudefteri.app.ui.theme.Cream
import com.surudefteri.app.ui.theme.Line
import com.surudefteri.app.ui.theme.MeadowDark
import com.surudefteri.app.ui.theme.MeadowSoft
import com.surudefteri.app.ui.theme.Night
import com.surudefteri.app.ui.theme.NightCard
import com.surudefteri.app.ui.theme.Soil
import com.surudefteri.app.ui.theme.SoilDim
import com.surudefteri.app.ui.theme.Wheat
import com.surudefteri.app.ui.theme.WheatInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.hypot
import kotlin.math.max

/** Elde sayımın parçaları (birkaç kare modunda birden fazla). */
object PhotoSession {
    class Part(
        val result: PhotoCounter.Result,
        /** Peş peşe çekilen karelerin sayıları (en iyisi seçildi). */
        val burstCounts: List<Int>,
        val removed: SnapshotStateMap<Int, Boolean> = mutableStateMapOf(),
        /** Bir şekle elle eklenen fazladan koyun (yapışık koyunlar). */
        val extra: SnapshotStateMap<Int, Int> = mutableStateMapOf(),
        /** Kaçırılan koyunlar: elle eklenen noktalar (0..1). */
        val added: SnapshotStateList<Offset> = mutableStateListOf(),
    ) {
        val count: Int
            get() = result.sheep.indices.count { removed[it] != true } + extra.values.sum() + added.size
    }

    val parts = mutableStateListOf<Part>()
    var multi by mutableStateOf(false)
    var startedAt = 0L

    val total: Int get() = parts.sumOf { it.count }

    fun reset() {
        parts.clear()
        startedAt = System.currentTimeMillis()
    }
}

private val TextDim = Color(0xFFA9B3AC)

@Composable
fun PhotoCountScreen(onBack: () -> Unit, onResult: () -> Unit) {
    CameraPermissionGate { PhotoCameraContent(onBack, onResult) }
}

@Composable
private fun PhotoCameraContent(onBack: () -> Unit, onResult: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val strong = remember { SheepDetector.isStrongDevice(context) }
    var burst by remember { mutableStateOf(strong) }
    var far by remember { mutableStateOf(false) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var stage by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val orientation = remember { DeviceOrientation(context) }

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        orientation.start()
        if (PhotoSession.parts.isEmpty()) PhotoSession.startedAt = System.currentTimeMillis()
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            try {
                val p = future.get()
                provider = p
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                // Fotoğraf: telefonun verebildiği en yüksek çözünürlük (uzaktaki koyunlar için).
                val selector = ResolutionSelector.Builder()
                    .setAllowedResolutionMode(ResolutionSelector.PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE)
                    .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                    .build()
                val ic = ImageCapture.Builder()
                    .setResolutionSelector(selector)
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                p.unbindAll()
                p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, ic)
                capture = ic
            } catch (e: Throwable) {
                CrashLog.record(context, "Fotoğraf kamerası açılamadı", e)
                error = "Kamera açılamadı."
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            provider?.unbindAll()
            view.keepScreenOn = false
            orientation.stop()
        }
    }

    fun shoot() {
        val ic = capture ?: return
        ic.targetRotation = orientation.surfaceRotation
        if (busy) return
        busy = true
        error = null
        progress = 0f
        scope.launch {
            val shots = if (burst) 3 else 1
            val longSide = if (far) 2880 else 1920
            try {
                // 1) Peş peşe kareleri çek (koyunlar kımıldar: birinde arkada kalan diğerinde görünür).
                val photos = ArrayList<Bitmap>()
                for (i in 0 until shots) {
                    stage = if (shots > 1) "Çekiliyor ${i + 1}/$shots" else "Çekiliyor"
                    photos += takePhoto(context, ic, maxSide = longSide)
                }
                // 2) Her kareyi say, en çok koyun bulunanı seç.
                val counter = withContext(Dispatchers.Default) { PhotoCounter.create(context) }
                if (counter == null) {
                    error = "Sayım modeli yüklenemedi."
                    return@launch
                }
                val results = ArrayList<PhotoCounter.Result>()
                try {
                    for ((i, photo) in photos.withIndex()) {
                        stage = if (shots > 1) "Sayılıyor ${i + 1}/$shots" else "Sayılıyor"
                        val r = withContext(Dispatchers.Default) {
                            counter.count(photo, longSide) { p -> progress = (i + p) / shots }
                        }
                        photo.recycle()
                        results += r
                    }
                } finally {
                    counter.close()
                }
                val best = results.maxBy { it.sheep.size }
                results.filter { it !== best }.forEach { it.image.recycle() }
                withContext(Dispatchers.Main) {
                    PhotoSession.parts += PhotoSession.Part(best, results.map { it.sheep.size })
                    onResult()
                }
            } catch (e: Throwable) {
                CrashLog.record(context, "Fotoğraf sayımı hatası", e)
                error = "Fotoğraf sayılamadı, tekrar dene."
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Night),
    ) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(onClick = onBack, color = Night.copy(alpha = 0.8f), shape = RoundedCornerShape(12.dp), modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, contentDescription = "Kapat", tint = Color.White) }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    if (PhotoSession.parts.isNotEmpty()) "Şimdiye kadar ${PhotoSession.total} koyun · ${PhotoSession.parts.size} kare" else "Elde say",
                    color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .background(Night.copy(alpha = 0.8f), RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
            Text(
                if (PhotoSession.multi && PhotoSession.parts.isNotEmpty()) "Az önce çektiğin kısmın devamını çek" else "Sürünün tamamı kadraja girsin",
                color = Color.White, fontSize = 13.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(14.dp)
                    .background(Night.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
            if (busy) {
                Column(
                    Modifier
                        .align(Alignment.Center)
                        .padding(32.dp)
                        .background(Night.copy(alpha = 0.92f), RoundedCornerShape(18.dp))
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(stage, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.size(width = 200.dp, height = 6.dp).clip(RoundedCornerShape(50)),
                        color = Wheat, trackColor = Color(0xFF2A332D),
                    )
                    Text("Fotoğraf parça parça inceleniyor", color = TextDim, fontSize = 12.sp)
                }
            }
            error?.let {
                Text(it, color = Color.White, modifier = Modifier.align(Alignment.Center).background(Night, RoundedCornerShape(10.dp)).padding(12.dp))
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(NightCard, RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(false to "Tek kare", true to "Birkaç kare").forEach { (m, label) ->
                    val active = PhotoSession.multi == m
                    Surface(
                        onClick = { if (!busy) PhotoSession.multi = m },
                        color = if (active) Cream else Color.Transparent,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(label, color = if (active) Soil else TextDim, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Text(
                if (PhotoSession.multi) "Sürü sığmıyorsa: bir kısmını çek, kaydır, devamını çek. Sayılar toplanır."
                else "Bütün sürü tek karede görünüyorsa. Fotoğraf parça parça, yüksek çözünürlükte incelenir.",
                color = TextDim, fontSize = 13.sp, textAlign = TextAlign.Center,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToggleChip("Peş peşe 3 kare", burst) { burst = !burst }
                ToggleChip("Uzak sürü (yavaş)", far) { far = !far }
            }
            Surface(
                onClick = { shoot() },
                color = Color.Transparent,
                shape = CircleShape,
                modifier = Modifier
                    .size(84.dp)
                    .border(5.dp, Color(0xFFF2B866), CircleShape),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(Modifier.size(62.dp).background(if (busy) TextDim else Wheat, CircleShape))
                }
            }
            Text("Fotoğrafla say · internetsiz", color = TextDim, fontSize = 13.sp)
        }
    }
}

@Composable
private fun ToggleChip(label: String, on: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = if (on) Color(0xFF2F5A47) else NightCard,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.border(1.dp, if (on) Color(0xFF5DCAA5) else Color(0xFF3A453E), RoundedCornerShape(10.dp)),
    ) {
        Text(
            (if (on) "✓ " else "") + label,
            color = if (on) Color.White else TextDim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

/** Tek fotoğraf çeker; döndürülmüş ve [maxSide]'a küçültülmüş bitmap döner. */
private suspend fun takePhoto(context: android.content.Context, ic: ImageCapture, maxSide: Int): Bitmap =
    suspendCancellableCoroutine { cont ->
        ic.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try {
                    val raw = image.toBitmap()
                    val rot = image.imageInfo.rotationDegrees
                    val longest = max(raw.width, raw.height)
                    val s = if (longest > maxSide) maxSide.toFloat() / longest else 1f
                    val m = Matrix().apply {
                        postScale(s, s)
                        postRotate(rot.toFloat())
                    }
                    val out = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
                    if (out !== raw) raw.recycle()
                    cont.resume(out)
                } catch (e: Throwable) {
                    cont.resumeWithException(e)
                } finally {
                    image.close()
                }
            }

            override fun onError(exception: ImageCaptureException) {
                cont.resumeWithException(exception)
            }
        })
    }

/** Sayılmış fotoğraf: şekiller boyalı, dokunarak düzeltilir. */
@Composable
fun PhotoResultScreen(expected: Int, onMore: () -> Unit, onRetake: () -> Unit, onDone: () -> Unit) {
    val part = PhotoSession.parts.lastOrNull()
    if (part == null) {
        LaunchedEffect(Unit) { onDone() }
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val r = part.result
    var saving by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var editTick by remember { mutableIntStateOf(0) }
    val transform = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 6f)
        offset = if (scale == 1f) Offset.Zero else offset + pan
    }
    // Şekil katmanı: düzeltme yapıldıkça yeniden çizilir.
    val overlay = remember(part, editTick, part.removed.size, part.extra.size) { buildOverlay(part) }
    val total = PhotoSession.total

    fun save() {
        if (saving) return
        saving = true
        scope.launch {
            withContext(Dispatchers.IO) { PhotoSession.parts.forEach { saveTraining(context, it) } }
            App.instance.db.dao().insertCount(
                CountRecord(time = PhotoSession.startedAt, counted = total, expected = expected, method = "foto",
                    note = if (PhotoSession.parts.size > 1) "${PhotoSession.parts.size} kare" else "")
            )
            withContext(Dispatchers.Main) {
                PhotoSession.parts.forEach { it.result.image.recycle() }
                PhotoSession.reset()
                onDone()
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SquareButton(onClick = onRetake) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Tekrar çek", tint = Soil) }
            Column {
                Text("Fotoğraf sayıldı", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Soil)
                Text(
                    "${r.tiles} parça · ${"%.1f".format(r.millis / 1000f)} sn" +
                        if (part.burstCounts.size > 1) " · kareler: ${part.burstCounts.joinToString(" / ")}" else "",
                    fontSize = 13.sp, color = SoilDim,
                )
            }
        }

        // Fotoğraf + şekiller; iki parmakla yakınlaştır, dokunarak düzelt
        Box(
            Modifier
                .fillMaxWidth()
                .height(320.dp)
                .clip(RoundedCornerShape(0.dp))
                .background(Night)
                .transformable(transform),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .aspectRatio(r.image.width.toFloat() / r.image.height)
                    .graphicsLayer {
                        scaleX = scale; scaleY = scale
                        translationX = offset.x; translationY = offset.y
                    }
                    .pointerInput(part) {
                        detectTapGestures(
                            onTap = { pos ->
                                handleTap(part, pos.x / size.width, pos.y / size.height, long = false)
                                editTick++
                            },
                            onLongPress = { pos ->
                                handleTap(part, pos.x / size.width, pos.y / size.height, long = true)
                                editTick++
                            },
                        )
                    },
            ) {
                Image(r.image.asImageBitmap(), contentDescription = "Sayılan fotoğraf", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                Image(overlay.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.None, modifier = Modifier.fillMaxSize())
                Canvas(Modifier.fillMaxSize()) {
                    part.added.forEach { p ->
                        val c = Offset(p.x * size.width, p.y * size.height)
                        drawCircle(Wheat, radius = 9.dp.toPx() / scale, center = c)
                        drawCircle(Color.White, radius = 9.dp.toPx() / scale, center = c, style = Stroke(2.dp.toPx() / scale))
                    }
                }
            }
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(if (PhotoSession.parts.size > 1) "Toplam (${PhotoSession.parts.size} kare)" else "Bulunan", fontSize = 13.sp, color = SoilDim)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("$total", fontSize = 60.sp, fontWeight = FontWeight.Bold, color = Soil, lineHeight = 60.sp)
                        Text(if (expected > 0) " / $expected" else " koyun", fontSize = 22.sp, color = SoilDim, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    if (PhotoSession.parts.size > 1) Text("Bu karede ${part.count}", fontSize = 13.sp, color = SoilDim)
                }
            }
            val flagged = r.sheep.indices.count { r.sheep[it].maybeMore && part.removed[it] != true && (part.extra[it] ?: 0) == 0 }
            Text(
                buildString {
                    append("Yanlış şekle dokun → silinir. Kaçan koyuna dokun → eklenir. Şekle basılı tut → +1 koyun (yapışık koyunlar).")
                    if (flagged > 0) append(" Turuncu $flagged şekil normalden büyük: içinde birden fazla koyun olabilir.")
                },
                fontSize = 13.sp, color = MeadowDark, lineHeight = 19.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MeadowSoft, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            )
            Surface(
                onClick = { save() },
                color = MeadowDark,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        if (saving) "Kaydediliyor…" else "Kaydet · " + if (expected > 0) "$total / $expected" else "$total",
                        color = Cream, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlineBox("Tekrar çek", Modifier.weight(1f), onRetake)
                OutlineBox("+ Devamını çek", Modifier.weight(1f), onMore)
            }
            Text("Model: ${PhotoCounterLabel.label}", fontSize = 12.sp, color = SoilDim)
        }
    }
}

private object PhotoCounterLabel {
    const val label = "YOLO11-seg · şekil tanıma · internetsiz"
}

/** Dokunma: şekil varsa sil/geri al (basılı tut: +1), yoksa elle eklenen noktayı sil ya da yeni nokta ekle. */
private fun handleTap(part: PhotoSession.Part, nx: Float, ny: Float, long: Boolean) {
    val r = part.result
    val ix = nx * r.image.width
    val iy = ny * r.image.height
    val gx = (ix / PhotoCounter.GRID).toInt()
    val gy = (iy / PhotoCounter.GRID).toInt()
    // Önce şeklin içine düşen, yoksa kutusu içine düşen en küçük koyun.
    var hit = -1
    var hitArea = Int.MAX_VALUE
    for ((i, s) in r.sheep.withIndex()) {
        val inMask = gx >= s.gx && gy >= s.gy && gx < s.gx + s.gw && gy < s.gy + s.gh && s.mask[(gy - s.gy) * s.gw + (gx - s.gx)]
        if (inMask && s.area < hitArea) { hit = i; hitArea = s.area }
    }
    if (hit < 0) {
        for ((i, s) in r.sheep.withIndex()) {
            if (ix >= s.left && ix <= s.right && iy >= s.top && iy <= s.bottom && s.area < hitArea) { hit = i; hitArea = s.area }
        }
    }
    if (hit >= 0) {
        if (long) {
            if (part.removed[hit] == true) part.removed.remove(hit)
            val e = (part.extra[hit] ?: 0) + 1
            if (e > 3) part.extra.remove(hit) else part.extra[hit] = e
        } else if (part.removed[hit] == true) {
            part.removed.remove(hit)
        } else {
            part.removed[hit] = true
            part.extra.remove(hit)
        }
        return
    }
    val aspect = r.image.width.toFloat() / r.image.height
    val near = part.added.indexOfFirst { hypot((it.x - nx) * aspect, it.y - ny) < 0.03f }
    if (near >= 0) part.added.removeAt(near) else part.added += Offset(nx, ny)
}

/** Şekilleri boyayan katman: yeşil = koyun, turuncu = belki birden fazla / elle artırılmış, silinen = boş. */
private fun buildOverlay(part: PhotoSession.Part): Bitmap {
    val r = part.result
    val w = r.gridW
    val h = r.gridH
    val px = IntArray(w * h)
    val green = 0x9940C98A.toInt()
    val edgeGreen = 0xFF1E7A4A.toInt()
    val orange = 0xA6E08A1E.toInt()
    val edgeOrange = 0xFFB3541E.toInt()
    for ((i, s) in r.sheep.withIndex()) {
        if (part.removed[i] == true) continue
        val more = (part.extra[i] ?: 0) > 0 || s.maybeMore
        val fill = if (more) orange else green
        val edge = if (more) edgeOrange else edgeGreen
        for (yy in 0 until s.gh) {
            val y = s.gy + yy
            if (y < 0 || y >= h) continue
            for (xx in 0 until s.gw) {
                if (!s.mask[yy * s.gw + xx]) continue
                val x = s.gx + xx
                if (x < 0 || x >= w) continue
                // Kenar: komşusu maske dışında olan hücre
                val border = xx == 0 || yy == 0 || xx == s.gw - 1 || yy == s.gh - 1 ||
                    !s.mask[yy * s.gw + xx - 1] || !s.mask[yy * s.gw + xx + 1] ||
                    !s.mask[(yy - 1) * s.gw + xx] || !s.mask[(yy + 1) * s.gw + xx]
                px[y * w + x] = if (border) edge else fill
            }
        }
    }
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
}

/** Sayılan fotoğrafı ve düzeltmeleri eğitim klasörüne yazar (modeli sürüne göre eğitmek için). */
private fun saveTraining(context: android.content.Context, part: PhotoSession.Part) {
    try {
        val dir = CountSession.trainingDir(context)
        val stamp = System.currentTimeMillis()
        val r = part.result
        FileOutputStream(File(dir, "foto_$stamp.jpg")).use { r.image.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val sheep = JSONArray()
        r.sheep.forEachIndexed { i, s ->
            sheep.put(JSONObject().apply {
                put("box", JSONArray(listOf(s.left / r.image.width, s.top / r.image.height, s.right / r.image.width, s.bottom / r.image.height)))
                put("score", s.score.toDouble())
                put("removed", part.removed[i] == true)
                put("extra", part.extra[i] ?: 0)
            })
        }
        val added = JSONArray()
        part.added.forEach { added.put(JSONArray(listOf(it.x, it.y))) }
        val json = JSONObject().apply {
            put("image", "foto_$stamp.jpg")
            put("width", r.image.width)
            put("height", r.image.height)
            put("sheep", sheep)
            put("added", added)
            put("count", part.count)
        }
        File(dir, "foto_$stamp.json").writeText(json.toString())
    } catch (_: Throwable) {
    }
}
