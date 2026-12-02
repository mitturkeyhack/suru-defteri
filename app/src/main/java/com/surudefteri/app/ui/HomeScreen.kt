package com.surudefteri.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.surudefteri.app.App
import com.surudefteri.app.data.CountRecord
import com.surudefteri.app.data.Direction
import com.surudefteri.app.ui.theme.Alert
import com.surudefteri.app.ui.theme.Meadow
import com.surudefteri.app.ui.theme.MeadowDark
import com.surudefteri.app.ui.theme.MeadowSoft
import com.surudefteri.app.ui.theme.Wheat
import com.surudefteri.app.ui.theme.WheatSoft
import kotlinx.coroutines.launch
import androidx.compose.foundation.border
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.PhotoCamera
import com.surudefteri.app.ui.theme.Cream
import com.surudefteri.app.ui.theme.Line
import com.surudefteri.app.ui.theme.Soil
import com.surudefteri.app.ui.theme.SoilDim
import com.surudefteri.app.ui.theme.WheatInk
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    expected: Int,
    onPhotoCount: () -> Unit,
    onLiveCount: () -> Unit,
    onVideoCount: () -> Unit,
    onCollect: () -> Unit,
    onSheepList: () -> Unit,
    onScan: () -> Unit,
) {
    val app = App.instance
    val dao = app.db.dao()
    val scope = rememberCoroutineScope()
    val activeCount by remember { dao.activeCount() }.collectAsStateWithLifecycle(initialValue = 0)
    val counts by remember { dao.counts() }.collectAsStateWithLifecycle(initialValue = emptyList())
    var showSettings by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<CountRecord?>(null) }
    val today = remember { SimpleDateFormat("EEEE, d MMMM", Locale("tr")).format(Date()).replaceFirstChar { it.uppercase() } }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(today, fontSize = 13.sp, color = SoilDim)
                    Text("Sürü Defteri", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Soil)
                }
                SquareButton(onClick = { showSettings = true }) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Ayarlar", tint = Soil)
                }
            }
        }

        item { HerdCard(expected, activeCount, counts.firstOrNull(), onEditExpected = { showSettings = true }) }

        item {
            // İki düğme aynı boyda olsun (alt yazı iki satıra inerse ikisi birlikte uzar).
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ModeButton(
                    icon = Icons.Rounded.PhotoCamera,
                    title = "Elde say",
                    subtitle = "Sürüye tut, fotoğrafla",
                    bg = Wheat, fg = WheatInk, iconBg = Color(0xFFF2B866), sub = WheatInk,
                    modifier = Modifier.weight(1f),
                    onClick = onPhotoCount,
                )
                ModeButton(
                    icon = Icons.Rounded.CenterFocusStrong,
                    title = "Kapıda say",
                    subtitle = "Çizgi · telefon sabit",
                    bg = MeadowDark, fg = Cream, iconBg = Color(0xFF2F5A47), sub = Color(0xFFCFE6D6),
                    modifier = Modifier.weight(1f),
                    onClick = onLiveCount,
                )
            }
        }

        item {
            ListAction(Icons.Rounded.Videocam, "Veri topla", "Eğitim için video kaydet", onCollect)
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallAction(Icons.Rounded.VideoLibrary, "Videodan say", Modifier.weight(1f), onVideoCount)
                SmallAction(Icons.Rounded.Pets, "Koyunlar", Modifier.weight(1f), onSheepList)
                SmallAction(Icons.Rounded.QrCodeScanner, "Küpe okut", Modifier.weight(1f), onScan)
            }
        }

        if (counts.isNotEmpty()) {
            item {
                Text(
                    "SON SAYIMLAR",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SoilDim,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            items(counts.take(30), key = { it.id }) { record ->
                Box(Modifier.combinedClickable(onClick = {}, onLongClick = { deleteTarget = record })) {
                    CountRow(record)
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                Box(Modifier.size(8.dp).background(Meadow, RoundedCornerShape(50)))
                Text("YOLO11 · internetsiz çalışıyor", fontSize = 12.sp, color = SoilDim)
            }
        }
    }

    if (showSettings) SettingsDialog(expected = app.prefs.expected.value, hasCards = activeCount > 0) { showSettings = false }

    deleteTarget?.let { record ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Bu sayım silinsin mi?") },
            text = { Text("${record.counted} / ${record.expected} · ${formatDate(record.time)}") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { dao.deleteCount(record.id) }
                    deleteTarget = null
                }) { Text("Sil", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Vazgeç") } },
        )
    }
}

@Composable
private fun HerdCard(expected: Int, activeCount: Int, last: CountRecord?, onEditExpected: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MeadowDark, RoundedCornerShape(20.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Kayıtlı sürü", fontSize = 13.sp, color = Color(0xFFB9CDBF))
                Text(if (expected > 0) "$expected" else "—", fontSize = 52.sp, fontWeight = FontWeight.Bold, color = Cream, lineHeight = 52.sp)
                if (expected > 0) {
                    Text(if (activeCount > 0) "koyun · kartlardan" else "koyun", fontSize = 14.sp, color = Color(0xFFD6E3D9))
                } else {
                    Surface(onClick = onEditExpected, color = Color.Transparent) {
                        Text("Sürü sayısını gir ›", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFF2B866))
                    }
                }
            }
            if (last != null && last.expected > 0) {
                val diff = last.expected - last.counted
                Pill(
                    when {
                        diff == 0 -> "Tamam"
                        diff > 0 -> "$diff eksik"
                        else -> "${-diff} fazla"
                    },
                    if (diff == 0) Color(0xFF2F5A47) else Wheat,
                    if (diff == 0) Color(0xFFCFE6D6) else WheatInk,
                )
            }
        }
        if (last != null) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF36574A)))
            Row {
                Text("Son sayım", fontSize = 14.sp, color = Color(0xFFB9CDBF), modifier = Modifier.weight(1f))
                Text(
                    relativeDays(last.time).replaceFirstChar { it.uppercase() } + " · " +
                        if (last.expected > 0) "${last.counted} / ${last.expected}" else "${last.counted}",
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Cream,
                )
            }
        }
    }
}

@Composable
private fun ModeButton(
    icon: ImageVector, title: String, subtitle: String,
    bg: Color, fg: Color, iconBg: Color, sub: Color,
    modifier: Modifier, onClick: () -> Unit,
) {
    Surface(onClick = onClick, color = bg, shape = RoundedCornerShape(18.dp), modifier = modifier.fillMaxHeight().heightIn(min = 122.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(40.dp).background(iconBg, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = fg)
            }
            Column {
                Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = fg)
                Text(subtitle, fontSize = 12.sp, color = sub)
            }
        }
    }
}

@Composable
private fun ListAction(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Line, RoundedCornerShape(18.dp)),
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(40.dp).background(MeadowSoft, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = MeadowDark)
            }
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Soil)
                Text(subtitle, fontSize = 13.sp, color = SoilDim)
            }
            Text("›", fontSize = 22.sp, color = SoilDim)
        }
    }
}

@Composable
private fun SmallAction(icon: ImageVector, title: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = Color.White,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.border(1.dp, Line, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(vertical = 14.dp, horizontal = 8.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = Meadow)
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Soil)
        }
    }
}

@Composable
private fun CountRow(record: CountRecord) {
    val diff = record.expected - record.counted
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(16.dp))
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(formatDate(record.time), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Soil)
            Text(
                (when (record.method) { "video" -> "Videodan"; "foto" -> "Elde (fotoğraf)"; else -> "Kapı" }) +
                    (if (record.lambs > 0) " · ${record.lambs} kuzu" else "") +
                    (if (record.note.isNotBlank()) " · ${record.note}" else ""),
                fontSize = 12.sp, color = SoilDim, maxLines = 1,
            )
        }
        Text(
            if (record.expected > 0) "${record.counted} / ${record.expected}" else "${record.counted}",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (record.expected <= 0 || diff == 0) Meadow else Alert,
        )
    }
}

@Composable
private fun SettingsDialog(expected: Int, hasCards: Boolean, onDismiss: () -> Unit) {
    val prefs = App.instance.prefs
    var value by remember { mutableStateOf(if (expected > 0) expected.toString() else "") }
    val direction by prefs.direction.collectAsStateWithLifecycle()
    val similar by prefs.includeSimilar.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text("Ayarlar") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.filter(Char::isDigit).take(5) },
                    label = { Text("Sürüdeki koyun sayısı") },
                    supportingText = {
                        Text(if (hasCards) "Koyun kartı varken kartlardaki sayı kullanılır." else "Sayımda \"kaç eksik\" bunun üzerinden hesaplanır.")
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                )
                Text("Varsayılan yön", style = MaterialTheme.typography.titleSmall)
                Direction.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { d ->
                            FilterChip(selected = d == direction, onClick = { prefs.setDirection(d) }, label = { Text(d.label) })
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Benzer hayvanları da say", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Model bazen koyunu \"inek\" sanıyor. Sürüde inek yoksa açık kalsın.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = similar, onCheckedChange = { prefs.setIncludeSimilar(it) })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                prefs.setExpected(value.toIntOrNull() ?: 0)
                onDismiss()
            }) { Text("Kaydet") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Kapat") } },
    )
}
