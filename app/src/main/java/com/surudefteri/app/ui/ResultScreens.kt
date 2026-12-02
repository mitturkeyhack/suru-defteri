package com.surudefteri.app.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.surudefteri.app.App
import com.surudefteri.app.count.CountSession
import com.surudefteri.app.data.CountRecord
import com.surudefteri.app.ui.theme.Cream
import com.surudefteri.app.ui.theme.Line
import com.surudefteri.app.ui.theme.Meadow
import com.surudefteri.app.ui.theme.MeadowDark
import com.surudefteri.app.ui.theme.MeadowSoft
import com.surudefteri.app.ui.theme.Night
import com.surudefteri.app.ui.theme.Soil
import com.surudefteri.app.ui.theme.SoilDim
import com.surudefteri.app.ui.theme.Wheat
import com.surudefteri.app.ui.theme.WheatInk
import com.surudefteri.app.ui.theme.WheatSoft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Amber800 = Color(0xFF6B3A08)

/** Sayım bitti: kaç koyun girdi, eksik var mı, belirsiz anlar. */
@Composable
fun ResultScreen(onReview: () -> Unit, onRecount: () -> Unit, onDone: () -> Unit) {
    val r = CountSession.result
    if (r == null) {
        LaunchedEffect(Unit) { onDone() }
        return
    }
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val total = CountSession.correctedCount()
    val answered = CountSession.answers.size
    val open = r.moments.size - answered
    val diff = r.expected - total

    fun save() {
        if (saving) return
        saving = true
        scope.launch {
            App.instance.db.dao().insertCount(
                CountRecord(
                    time = r.startedAt,
                    counted = total,
                    expected = r.expected,
                    method = r.method,
                    note = note.trim(),
                    lambs = r.lambs,
                )
            )
            // Ekran geçişi her zaman ana iş parçacığında yapılmalı.
            withContext(Dispatchers.Main) {
                CountSession.result = null
                onDone()
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SquareButton(onClick = onRecount) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Geri", tint = Soil) }
            Column {
                Text("Sayım bitti", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Soil)
                Text(
                    formatDate(r.startedAt) + " · " + (if (r.method == "video") "videodan" else formatElapsed(r.durationMs)),
                    fontSize = 13.sp,
                    color = SoilDim,
                )
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(20.dp))
                .border(1.dp, Line, RoundedCornerShape(20.dp))
                .padding(vertical = 22.dp, horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Kapıdan giren", fontSize = 13.sp, color = SoilDim)
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$total", fontSize = 80.sp, fontWeight = FontWeight.Bold, color = Soil, lineHeight = 80.sp)
                if (r.expected > 0) Text(" / ${r.expected}", fontSize = 32.sp, color = Color(0xFF8A938C), modifier = Modifier.padding(bottom = 10.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Text("Koyun ${(total - r.lambs).coerceAtLeast(0)}", fontSize = 14.sp, color = SoilDim)
                Text("Kuzu ${r.lambs}", fontSize = 14.sp, color = SoilDim)
                if (r.returned > 0) Text("Geri dönen ${r.returned}", fontSize = 14.sp, color = SoilDim)
            }
            if (answered > 0) Text("$answered düzeltme uygulandı", fontSize = 12.sp, color = Meadow)
        }

        when {
            r.expected <= 0 -> Unit
            diff == 0 -> InfoCard(MeadowSoft, MeadowDark, Meadow, Icons.Rounded.Check, "Sürü tam", "Beklenen ${r.expected} koyunun hepsi sayıldı.")
            diff > 0 -> InfoCard(
                WheatSoft, Amber800, Wheat, Icons.Rounded.PriorityHigh, "$diff koyun eksik",
                if (open > 0) "Videoda $open belirsiz an var. Koyunlar sıkışık geçmiş olabilir, önce onlara bak."
                else "Koyunlar üst üste geçtiyse sayı eksik çıkabilir. Emin değilsen tekrar say.",
            )
            else -> InfoCard(
                WheatSoft, Amber800, Wheat, Icons.Rounded.PriorityHigh, "${-diff} fazla sayıldı",
                if (open > 0) "$open belirsiz an var; iki kez sayılan koyun olabilir." else "Geri dönüp tekrar geçen koyun olmuş olabilir.",
            )
        }

        if (r.moments.isNotEmpty()) {
            Surface(onClick = onReview, color = MeadowDark, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().height(58.dp)) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Cream)
                    Text(
                        if (open > 0) "  Belirsiz anları kontrol et ($open)" else "  Belirsiz anlara tekrar bak",
                        color = Cream, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlineBox("Tekrar say", Modifier.weight(1f), onRecount)
            OutlineBox(if (saving) "Kaydediliyor…" else "Kaydet", Modifier.weight(1f)) { save() }
        }

        OutlinedTextField(
            value = note,
            onValueChange = { note = it.take(200) },
            label = { Text("Not") },
            placeholder = { Text("Örn: 2 koyun dere tarafında kaldı") },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Color.White, focusedContainerColor = Color.White),
            modifier = Modifier.fillMaxWidth(),
        )
        Text("Model: ${r.modelLabel}", fontSize = 12.sp, color = SoilDim)
    }
}

/** Belirsiz anları tek tek gösterir; kullanıcı gerçekte kaç koyun geçtiğini seçer. */
@Composable
fun ReviewScreen(onBack: () -> Unit) {
    val r = CountSession.result
    if (r == null || r.moments.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var index by remember { mutableIntStateOf(r.moments.indexOfFirst { it.id !in CountSession.answers }.coerceAtLeast(0)) }
    val moment = r.moments[index]
    val image = remember(moment.imagePath) { BitmapFactory.decodeFile(moment.imagePath) }
    val chosen = CountSession.answers[moment.id] ?: moment.modelDelta.coerceAtLeast(0)
    val total = CountSession.correctedCount()

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SquareButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Sonuca dön", tint = Soil) }
            Column {
                Text("Belirsiz an ${index + 1} / ${r.moments.size}", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Soil)
                Text(if (r.method == "video") "Videoda ${formatElapsed(moment.atMs)}" else "Sayımın ${formatElapsed(moment.atMs)}. saniyesi", fontSize = 13.sp, color = SoilDim)
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(290.dp)
                .background(Night),
            contentAlignment = Alignment.Center,
        ) {
            if (image != null) {
                Image(image.asImageBitmap(), contentDescription = "Belirsiz anın karesi", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            } else {
                Text("Kare yüklenemedi", color = Color.White)
            }
        }

        // Anların yeri
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            r.moments.forEachIndexed { i, m ->
                val done = m.id in CountSession.answers
                Box(
                    Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            when {
                                i == index -> Wheat
                                done -> Meadow
                                else -> Line
                            }
                        )
                )
            }
        }

        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    when (moment.modelDelta) {
                        1 -> "Model bu anda 1 koyun saydı"
                        0 -> "Model bu anda koyun saymadı"
                        else -> "Model bu anda 1 koyunu geri saydı"
                    },
                    fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Soil,
                )
                Text(
                    (if (moment.reason.isNotBlank()) moment.reason + ". " else "") + "Turuncu kutudaki yerden gerçekte kaç koyun geçti?",
                    fontSize = 14.sp, color = SoilDim,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(0 to "Hiç geçmedi", 1 to "1 koyun", 2 to "2 koyun").forEach { (n, label) ->
                    val active = n == chosen && moment.id in CountSession.answers
                    Surface(
                        onClick = {
                            CountSession.answers[moment.id] = n
                            CountSession.addToTraining(context, moment, n)
                        },
                        color = if (active) MeadowDark else Color.White,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(76.dp)
                            .border(if (active) 2.dp else 1.dp, if (active) MeadowDark else Line, RoundedCornerShape(16.dp)),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text("$n", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = if (active) Cream else Soil)
                            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (active) Cream else Soil)
                        }
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MeadowSoft, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.FileDownload, contentDescription = null, tint = MeadowDark, modifier = Modifier.size(18.dp))
                Text("Düzeltmen bu kareyle birlikte eğitim verisine eklenir.", fontSize = 13.sp, color = MeadowDark)
            }

            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Toplam: ", fontSize = 14.sp, color = SoilDim)
                Text(if (r.expected > 0) "$total / ${r.expected}" else "$total", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Soil)
                Spacer(Modifier.weight(1f))
                val last = index == r.moments.size - 1
                Surface(
                    onClick = { if (last) onBack() else index++ },
                    color = MeadowDark,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(52.dp),
                ) {
                    Box(Modifier.padding(horizontal = 22.dp), contentAlignment = Alignment.Center) {
                        Text(if (last) "Bitti" else "Sonraki an", color = Cream, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoCard(bg: Color, fg: Color, badge: Color, icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(18.dp))
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp).background(badge, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = if (badge == Wheat) WheatInk else Color.White, modifier = Modifier.size(20.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = fg)
            Text(body, fontSize = 14.sp, color = fg, lineHeight = 20.sp)
        }
    }
}

@Composable
fun SquareButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        color = Color.White,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .size(44.dp)
            .border(1.dp, Line, RoundedCornerShape(12.dp)),
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
fun OutlineBox(text: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = Color.White,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .height(52.dp)
            .border(1.dp, Line, RoundedCornerShape(14.dp)),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Soil)
        }
    }
}
