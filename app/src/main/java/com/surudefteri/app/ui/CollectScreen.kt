package com.surudefteri.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.surudefteri.app.CrashLog
import com.surudefteri.app.count.CountSession
import com.surudefteri.app.count.DeviceOrientation
import com.surudefteri.app.ui.theme.Cream
import com.surudefteri.app.ui.theme.Line
import com.surudefteri.app.ui.theme.Meadow
import com.surudefteri.app.ui.theme.MeadowDark
import com.surudefteri.app.ui.theme.Night
import com.surudefteri.app.ui.theme.Soil
import com.surudefteri.app.ui.theme.SoilDim
import com.surudefteri.app.ui.theme.WheatSoft
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class CollectMode(val key: String, val label: String, val tip: String) {
    GATE("kapi", "Kapı geçişi", "Kapının yukarısından, koyunlar girerken. En değerli veri bu."),
    PASTURE("mera", "Mera", "Seyrek sürü, yakın ve uzak. Telefonu yavaşça gezdir."),
    LAMB("kuzu", "Kuzu", "Kuzuları yakından çek; model koyundan ayırmayı öğrensin."),
}

private data class SavedVideo(val uri: Uri, val name: String, val durationMs: Long, val date: Long, val height: Int)

private const val FOLDER = "SuruDefteri"
private const val TARGET = 10

/** Eğitim için video toplar: kayıtlar telefonun Videolar/SuruDefteri klasörüne gider. */
@Composable
fun CollectScreen(onBack: () -> Unit) {
    CameraPermissionGate { CollectContent(onBack) }
}

@SuppressLint("MissingPermission")
@Composable
private fun CollectContent(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    var mode by remember { mutableStateOf(CollectMode.GATE) }
    var videos by remember { mutableStateOf(loadVideos(context)) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    val trainingFrames = remember(videos) { CountSession.trainingDir(context).listFiles()?.size ?: 0 }
    var storageGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT >= 29 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        )
    }
    val storageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { storageGranted = it }
    var refresh by remember { mutableIntStateOf(0) }

    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val orientation = remember { DeviceOrientation(context) }

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        orientation.start()
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            try {
                val p = future.get()
                provider = p
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(Quality.FHD, FallbackStrategy.lowerQualityOrHigherThan(Quality.HD)))
                    .build()
                val capture = VideoCapture.withOutput(recorder)
                p.unbindAll()
                p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                videoCapture = capture
            } catch (e: Throwable) {
                CrashLog.record(context, "Video kamerası açılamadı", e)
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            recording?.stop()
            provider?.unbindAll()
            view.keepScreenOn = false
            orientation.stop()
        }
    }

    LaunchedEffect(recording) {
        elapsed = 0
        while (recording != null) {
            delay(1000)
            elapsed += 1000
        }
    }

    LaunchedEffect(refresh) { videos = loadVideos(context) }

    fun toggleRecord() {
        recording?.let {
            it.stop()
            recording = null
            return
        }
        if (!storageGranted) {
            storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        val capture = videoCapture ?: return
        // Telefon nasıl tutulduysa video öyle düz kaydedilsin (ekran döndürme kapalı olsa da).
        capture.targetRotation = orientation.surfaceRotation
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "${mode.key}_$stamp")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/$FOLDER")
        }
        val options = MediaStoreOutputOptions.Builder(context.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values)
            .build()
        recording = try {
            capture.output.prepareRecording(context, options).start(ContextCompat.getMainExecutor(context)) { event ->
                if (event is VideoRecordEvent.Finalize) {
                    if (event.hasError()) {
                        Toast.makeText(context, "Kayıt kaydedilemedi", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Video kaydedildi", Toast.LENGTH_SHORT).show()
                    }
                    refresh++
                }
            }
        } catch (e: Throwable) {
            CrashLog.record(context, "Video kaydı başlamadı", e)
            null
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SquareButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Geri", tint = Soil) }
            Column {
                Text("Veri topla", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Soil)
                Text("Model senin sürüne alışsın", fontSize = 13.sp, color = SoilDim)
            }
        }

        Text("NE ÇEKİYORSUN?", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = SoilDim)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CollectMode.entries.forEach { m ->
                val active = m == mode
                Surface(
                    onClick = { if (recording == null) mode = m },
                    color = if (active) MeadowDark else Color.White,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .border(if (active) 2.dp else 1.dp, if (active) MeadowDark else Line, RoundedCornerShape(12.dp)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(m.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (active) Cream else Soil)
                    }
                }
            }
        }
        Text(mode.tip, fontSize = 13.sp, color = SoilDim)

        // Kamera önizleme + kayıt düğmesi
        Box(
            Modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Night),
        ) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            if (recording != null) {
                Row(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .background(Night.copy(alpha = 0.8f), RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(9.dp).background(Color(0xFFE5484D), CircleShape))
                    Text(formatElapsed(elapsed), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                onClick = { toggleRecord() },
                color = Color(0xFFE8C9C4),
                shape = CircleShape,
                modifier = Modifier.size(88.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(if (recording != null) 34.dp else 70.dp)
                            .background(Color(0xFFE5484D), if (recording != null) RoundedCornerShape(8.dp) else CircleShape)
                    )
                }
            }
            Text(if (recording != null) "Kaydı durdur" else "Kaydı başlat", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Soil)
        }

        Column(
            Modifier
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(16.dp))
                .border(1.dp, Line, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("Telefonu sabit tut (yatay ya da dik fark etmez)", "Zoom yok", "20–30 saniye yeterli").forEach {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("✓", color = Meadow, fontWeight = FontWeight.Bold)
                    Text(it, fontSize = 14.sp, color = Soil)
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("TOPLANAN VİDEOLAR", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = SoilDim, modifier = Modifier.weight(1f))
            Text("${videos.size} / $TARGET", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Soil)
        }
        LinearProgressIndicator(
            progress = { (videos.size.toFloat() / TARGET).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
            color = Meadow,
            trackColor = Line,
        )
        if (videos.isEmpty()) {
            Text("Henüz video yok. Kaydettiğin videolar telefonun Videolar › $FOLDER klasöründe durur.", fontSize = 13.sp, color = SoilDim)
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Color.White, RoundedCornerShape(16.dp))
                    .border(1.dp, Line, RoundedCornerShape(16.dp)),
            ) {
                videos.take(20).forEachIndexed { i, v ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(modeLabel(v.name) + " · " + SimpleDateFormat("d MMMM HH:mm", Locale("tr")).format(Date(v.date)), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Soil)
                            Text("${v.durationMs / 1000} sn" + if (v.height > 0) " · ${v.height}p" else "", fontSize = 12.sp, color = SoilDim)
                        }
                    }
                    if (i < videos.take(20).size - 1) Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFECE7DC)))
                }
            }
        }
        if (trainingFrames > 0) {
            Text("Kontrol ekranından eklenen eğitim karesi: $trainingFrames", fontSize = 13.sp, color = SoilDim)
        }

        val canShare = videos.isNotEmpty() || trainingFrames > 0
        Surface(
            onClick = { if (canShare) shareAll(context, videos) },
            color = if (canShare) MeadowDark else Color(0xFFC9CFC9),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    when {
                        !canShare -> "Eğitime gönder · önce video çek"
                        videos.size < TARGET -> "Eğitime gönder (Drive'a yükle) · ${TARGET - videos.size} video daha iyi olur"
                        else -> "Eğitime gönder (Drive'a yükle)"
                    },
                    color = if (canShare) Cream else Color(0xFF4A544D),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
        Text(
            "Videoları Drive'a yükleyip bağlantısını Claude'a gönder; model senin sürünle eğitilir ve sonraki güncellemeyle telefona gelir.",
            fontSize = 12.sp,
            color = SoilDim,
            modifier = Modifier
                .background(WheatSoft, RoundedCornerShape(12.dp))
                .padding(12.dp),
        )
    }
}

private fun modeLabel(name: String): String = when {
    name.startsWith("kapi") -> "Kapı"
    name.startsWith("mera") -> "Mera"
    name.startsWith("kuzu") -> "Kuzu"
    else -> "Video"
}

private fun loadVideos(context: Context): List<SavedVideo> {
    val out = ArrayList<SavedVideo>()
    try {
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.WIDTH,
        )
        val (selection, args) = if (Build.VERSION.SDK_INT >= 29) {
            "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?" to arrayOf("Movies/$FOLDER%")
        } else {
            @Suppress("DEPRECATION")
            "${MediaStore.Video.Media.DATA} LIKE ?" to arrayOf("%/Movies/$FOLDER/%")
        }
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, projection, selection, args,
            "${MediaStore.Video.Media.DATE_ADDED} DESC",
        )?.use { c ->
            val id = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val name = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val dur = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val date = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            val h = c.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
            val w = c.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
            while (c.moveToNext()) {
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(id))
                val short = minOf(c.getInt(h), c.getInt(w))
                out += SavedVideo(uri, c.getString(name) ?: "", c.getLong(dur), c.getLong(date) * 1000, short)
            }
        }
    } catch (_: Throwable) {
    }
    return out
}

private fun shareAll(context: Context, videos: List<SavedVideo>) {
    val uris = ArrayList<Uri>()
    videos.forEach { uris += it.uri }
    CountSession.trainingDir(context).listFiles()?.forEach { f ->
        try {
            uris += FileProvider.getUriForFile(context, context.packageName + ".files", f)
        } catch (_: Throwable) {
        }
    }
    if (uris.isEmpty()) return
    val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "*/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Eğitim verisini gönder").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
