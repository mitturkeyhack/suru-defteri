package com.surudefteri.app.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.surudefteri.app.ui.theme.Cream
import com.surudefteri.app.ui.theme.Line
import com.surudefteri.app.ui.theme.MeadowDark
import com.surudefteri.app.ui.theme.Soil
import com.surudefteri.app.ui.theme.SoilDim
import com.surudefteri.app.ui.theme.Wheat
import com.surudefteri.app.ui.theme.WheatInk

/** Kapıda sayım için ilk kurulum: telefon geçidin tam üstünde, aşağı bakmalı. */
@Composable
fun GateSetupScreen(onBack: () -> Unit, onContinue: () -> Unit) {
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
                Text("Kapıda say", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Soil)
                Text("İlk kurulum · bir kere yapılır", fontSize = 13.sp, color = SoilDim)
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(18.dp))
                .border(1.dp, Line, RoundedCornerShape(18.dp))
                .padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            SetupDrawing(Modifier.fillMaxWidth().height(200.dp))
        }

        Step(1, "Dar bir geçit seç.", "Koyunlar 1–3 yan yana geçsin: ağıl kapısı ya da iki panelle yapılan koridor.")
        Step(2, "Telefonu tam üstüne as, aşağı baksın.", "2,5–4 metre yukarıda; geçidin tamamı ekrana girsin. Prize takılı olursa uzun sayımlarda pil bitmez.")
        Step(3, "Çizgiyi geçidin ortasına sürükle.", "Koyunlar çizgiyi geçtikçe noktası turuncuya döner ve sayılır. Giriş yönünü sol alttaki düğmeden seç.")

        Spacer(Modifier.height(4.dp))
        Surface(onClick = onContinue, color = Wheat, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text("Kameraya geç", color = WheatInk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Step(n: Int, title: String, body: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(14.dp))
            .border(1.dp, Line, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(28.dp).background(MeadowDark, CircleShape), contentAlignment = Alignment.Center) {
            Text("$n", color = Cream, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(title) }
                append(" ")
                append(body)
            },
            fontSize = 14.sp, color = Soil, lineHeight = 20.sp,
        )
    }
}

@Composable
private fun SetupDrawing(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2
        val grey = Color(0xFF8A938C)
        // Direk ve askı
        drawLine(Color(0xFF5C665F), Offset(w * 0.2f, h * 0.06f), Offset(w * 0.8f, h * 0.06f), 4.dp.toPx())
        drawLine(Color(0xFF5C665F), Offset(cx, h * 0.06f), Offset(cx, h * 0.22f), 3.dp.toPx())
        // Telefon
        drawRoundRect(MeadowDark, Offset(cx - 18.dp.toPx(), h * 0.22f), Size(36.dp.toPx(), 22.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
        val lens = Offset(cx, h * 0.22f + 22.dp.toPx())
        drawCircle(Wheat, 4.dp.toPx(), lens)
        // Görüş alanı
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
        drawLine(Wheat, lens, Offset(w * 0.32f, h * 0.8f), 1.5.dp.toPx(), pathEffect = dash)
        drawLine(Wheat, lens, Offset(w * 0.68f, h * 0.8f), 1.5.dp.toPx(), pathEffect = dash)
        // Geçit kenarları ve sayım çizgisi
        drawLine(grey, Offset(w * 0.32f, h * 0.48f), Offset(w * 0.32f, h * 0.98f), 3.dp.toPx())
        drawLine(grey, Offset(w * 0.68f, h * 0.48f), Offset(w * 0.68f, h * 0.98f), 3.dp.toPx())
        drawLine(Wheat, Offset(w * 0.32f, h * 0.76f), Offset(w * 0.68f, h * 0.76f), 3.dp.toPx())
        // Koyunlar (tepeden)
        val wool = Color(0xFFE9E4D8)
        listOf(Offset(w * 0.45f, h * 0.64f), Offset(w * 0.56f, h * 0.88f)).forEach { c ->
            drawOval(wool, Offset(c.x - 14.dp.toPx(), c.y - 20.dp.toPx()), Size(28.dp.toPx(), 40.dp.toPx()))
            drawOval(grey, Offset(c.x - 14.dp.toPx(), c.y - 20.dp.toPx()), Size(28.dp.toPx(), 40.dp.toPx()), style = Stroke(1.dp.toPx()))
        }
    }
}
