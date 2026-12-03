package it.ecobot.controller

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Full-screen connection to the robot's own Wi-Fi network, replacing the old dialog. */
@Composable
internal fun ConnectScreen(state: RobotState, connect: (Boolean) -> Unit, wifiSettings: () -> Unit, editSsid: (String) -> Unit,
                           takeControl: () -> Unit, disconnect: () -> Unit, onClose: () -> Unit) {
    Surface(color = Paper, modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.safeDrawingPadding()) {
            Column(Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.offset(x = (-12).dp)) {
                    IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) { Icon(EcoIcons.Back, "Torna ai comandi", Modifier.size(22.dp)) }
                    Eyebrow("PRIMA DI GUIDARE")
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DisplayTitle("Collega il robot")
                    Text("Il robot crea la sua rete Wi-Fi. Funziona anche senza Internet.", color = MutedPaper, fontSize = 16.sp, lineHeight = 23.sp)
                }
                LinkIllustration()
                if (state.connecting || state.connected || state.message.isNotEmpty()) StatusCard(state)

                if (!state.connected) {
                    Step(done = true, number = "1", title = "Accendi il robot", body = "Attendi qualche secondo che parta la sua rete.")
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.size(30.dp).border(2.dp, Night, CircleShape), contentAlignment = Alignment.Center) {
                            Text("2", fontFamily = Condensed, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(state.ssid, editSsid, label = { Text("Nome della rete del robot") }, singleLine = true,
                                enabled = !state.connecting, textStyle = TextStyle(fontFamily = Mono, fontSize = 17.sp), modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Night, focusedBorderColor = Armor,
                                    unfocusedContainerColor = Card, focusedContainerColor = Card, disabledContainerColor = Card))
                            Text("È il nome scelto nella scheda Robot. Lo ricordiamo per la prossima volta.", color = MutedPaper, fontSize = 13.sp)
                        }
                    }
                }

                Spacer(Modifier.weight(1f))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!state.connected) {
                        if (Build.VERSION.SDK_INT in 29..32) Row(Modifier.fillMaxWidth().background(PaperShade, RoundedCornerShape(12.dp)).padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(EcoIcons.Info, null, Modifier.size(18.dp), tint = Armor)
                            Text("Su Android 10–12 può servire attivare la posizione per la richiesta Wi-Fi.", fontSize = 13.sp, color = MutedPaper)
                        }
                        GoldButton(if (state.connecting) "Connessione in corso…" else "Collega il robot", onClick = { connect(false) },
                            enabled = !state.connecting && state.ssid.isNotBlank(), onPaper = true, modifier = Modifier.fillMaxWidth())
                        LineButton("Sono già collegato al suo Wi-Fi", onClick = { connect(true) }, enabled = !state.connecting, modifier = Modifier.fillMaxWidth())
                        if (state.connecting) TextButton(onClick = disconnect, modifier = Modifier.fillMaxWidth()) { Text("Annulla connessione", color = Armor, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
                        else TextButton(onClick = wifiSettings, modifier = Modifier.fillMaxWidth()) { Text("Apri impostazioni Wi-Fi", color = Armor, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
                    } else {
                        if (!state.ready) GoldButton("Riprendi controllo", onClick = takeControl, onPaper = true, modifier = Modifier.fillMaxWidth())
                        else GoldButton("Vai ai comandi", onClick = onClose, onPaper = true, modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = disconnect, modifier = Modifier.fillMaxWidth()) { Text("Disconnetti", color = Armor, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusCard(state: RobotState) {
    Surface(color = Card, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.5.dp, if (state.connected) Night else PaperLine)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.connected) Box(Modifier.size(30.dp).background(Night, CircleShape), contentAlignment = Alignment.Center) {
                Icon(EcoIcons.Check, null, Modifier.size(16.dp), tint = Gold)
            } else if (state.connecting) CircularProgressIndicator(Modifier.size(26.dp), color = Armor, strokeWidth = 3.dp)
            else Icon(EcoIcons.Warning, null, Modifier.size(24.dp), tint = AlertDark)
            Column(Modifier.weight(1f)) {
                Text(if (state.connected && state.ssid.isNotBlank()) "${state.status} · ${state.ssid}" else state.status, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                if (state.message.isNotEmpty()) Text(state.message, color = MutedPaper, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun Step(done: Boolean, number: String, title: String, body: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(30.dp).background(Night, CircleShape), contentAlignment = Alignment.Center) {
            if (done) Icon(EcoIcons.Check, null, Modifier.size(16.dp), tint = Gold)
            else Text(number, color = Gold, fontFamily = Condensed, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
        }
        Column(Modifier.padding(top = 3.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(body, color = MutedPaper, fontSize = 14.sp)
        }
    }
}

/** Phone ⇢ robot: a decorative banner with the mascot. */
@Composable
private fun LinkIllustration() {
    Row(Modifier.fillMaxWidth().height(92.dp).background(Night, RoundedCornerShape(18.dp)).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(width = 34.dp, height = 56.dp)) {
            val s = 2.5.dp.toPx()
            drawRoundRect(OnNight, Offset(s / 2, s / 2), Size(size.width - s, size.height - s), CornerRadius(7.dp.toPx()), style = Stroke(s))
            drawLine(OnNight, Offset(size.width * .35f, size.height * .86f), Offset(size.width * .65f, size.height * .86f), s, StrokeCap.Round)
        }
        Canvas(Modifier.weight(1f).height(30.dp)) {
            val y = size.height / 2; val s = 2.5.dp.toPx()
            drawLine(Gold, Offset(10.dp.toPx(), y), Offset(size.width - 10.dp.toPx(), y), s, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(1f, 10.dp.toPx())))
            val c = Offset(size.width / 2, y); val r = 11.dp.toPx()
            drawCircle(Night, r, c); drawCircle(Gold, r, c, style = Stroke(2.dp.toPx()))
            drawArc(Gold, 215f, 110f, false, c - Offset(r * .62f, r * .45f), Size(r * 1.24f, r * 1.24f), style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
            drawCircle(Gold, 1.8.dp.toPx(), c + Offset(0f, r * .35f))
        }
        Mascot(70.dp)
    }
}
