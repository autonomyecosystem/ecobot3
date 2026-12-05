package it.ecobot.controller

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.ecobot.controller.usb.*

@Composable
fun EcobotRoot(robot: RobotViewModel, usb: UsbInstallViewModel, connect: (Boolean)->Unit, wifiSettings: ()->Unit) {
    val installation by UsbInstaller.state.collectAsStateWithLifecycle()
    var route by rememberSaveable { mutableStateOf(if(installation.busy) "install" else "start") }
    val back = { robot.disconnect(); route = "start" }
    BackHandler(enabled = route != "start") { if (!installation.busy) back() }
    when(route) {
        "guide" -> EcobotApp(robot, connect, wifiSettings, back)
        "privacy" -> EcobotTheme(paper = true) { PrivacyScreen(onBack = back) }
        else -> EcobotTheme(paper = true) {
            Surface(color = Paper, modifier = Modifier.fillMaxSize().blueprintGrid()) {
                Column(Modifier.safeDrawingPadding().fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SunEmblem(36.dp, rays = Night, outline = Night)
                        Column(Modifier.weight(1f)) {
                            Text("ECOBOT-3", fontFamily = Condensed, fontWeight = FontWeight.ExtraBold, fontSize = 23.sp, lineHeight = 24.sp)
                            Eyebrow("IL TUO ROBOT, DAL TELEFONO", color = MutedPaper)
                        }
                        if (route == "start") OutlinedIconButton(onClick = { route = "privacy" }, modifier = Modifier.size(44.dp),
                            border = BorderStroke(1.dp, PaperLine), colors = IconButtonDefaults.outlinedIconButtonColors(containerColor = Card, contentColor = InkText)) {
                            Icon(EcoIcons.Shield, "Informativa privacy", Modifier.size(20.dp))
                        }
                    }
                    if (route == "start") StartChoice(onGuide = { route = "guide" }, onInstall = { usb.scan(); route = "install" })
                    else UsbInstaller(usb, installation, onGuide = { route = "guide" }, onBack = back)
                }
            }
        }
    }
}

private fun Modifier.blueprintGrid() = drawBehind {
    val step = 24.dp.toPx(); val line = InkText.copy(alpha = .05f)
    var x = 0f; while (x < size.width) { drawLine(line, Offset(x, 0f), Offset(x, size.height), 1f); x += step }
    var y = 0f; while (y < size.height) { drawLine(line, Offset(0f, y), Offset(size.width, y), 1f); y += step }
}

@Composable
private fun StartChoice(onGuide: () -> Unit, onInstall: () -> Unit) {
    val configuration = LocalConfiguration.current
    val mascot: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier.size(240.dp, 220.dp)) {
            Mascot(220.dp, Modifier.align(Alignment.Center), description = "La mascotte solare di ECOBOT-3")
            Box(Modifier.align(Alignment.BottomEnd).rotate(-12f).size(72.dp)
                .background(Gold, CircleShape).border(1.5.dp, Night, CircleShape), contentAlignment = Alignment.Center) {
                Text("SENZA\nINTERNET", color = Night, fontFamily = Mono, fontSize = 9.sp, lineHeight = 11.sp, letterSpacing = .6.sp, textAlign = TextAlign.Center)
            }
        }
    }
    val choices: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Eyebrow("PER INIZIARE", color = AlertDark)
                DisplayTitle("Il robot ha già il firmware ECOBOT?", size = 36)
            }
            ChoiceCard("Sì, è pronto", "Collegati al suo Wi-Fi e guidalo.", EcoIcons.Wifi, dark = true, onClick = onGuide)
            ChoiceCard("No, prima installazione", "Installa il firmware con un cavo USB OTG.", EcoIcons.Download, dark = false, onClick = onInstall)
            Text("Firmware delle tre schede incluso · Nessun account · Niente pubblicità", Modifier.fillMaxWidth().padding(top = 8.dp),
                color = MutedPaper, fontFamily = Mono, fontSize = 11.sp, lineHeight = 16.sp, textAlign = TextAlign.Center)
        }
    }
    // In landscape the mascot moves beside the choices, so both answers stay visible without scrolling.
    if (configuration.screenWidthDp > configuration.screenHeightDp) Row(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
        mascot(Modifier); Box(Modifier.weight(1f).widthIn(max = 560.dp)) { choices() }
    } else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        mascot(Modifier.align(Alignment.CenterHorizontally)); choices()
    }
}

@Composable
private fun ChoiceCard(title: String, body: String, icon: ImageVector, dark: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Surface(onClick = onClick, shape = shape, color = if (dark) Night else Card, contentColor = if (dark) OnNight else InkText,
        border = if (dark) null else BorderStroke(1.5.dp, Night),
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp).solidShadow(if (dark) Color(0xFF0A1426) else Night, shape, 6.dp)) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(48.dp).background(if (dark) Gold else Armor, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(26.dp), tint = if (dark) Night else Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text(title, color = if (dark) Gold else InkText, fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 24.sp)
                Text(body, color = if (dark) SkySoft else MutedPaper, fontSize = 14.sp, lineHeight = 19.sp)
            }
            Icon(EcoIcons.Forward, null, Modifier.size(22.dp), tint = if (dark) Gold else InkText)
        }
    }
}

@Composable
private fun UsbInstaller(model: UsbInstallViewModel, state: InstallState, onGuide: ()->Unit, onBack: ()->Unit) {
    val devices by model.devices.collectAsStateWithLifecycle()
    val message by model.message.collectAsStateWithLifecycle()
    val waiting by model.waiting.collectAsStateWithLifecycle()
    var selectedBoard by rememberSaveable { mutableStateOf("") }
    var selectedDevice by rememberSaveable { mutableIntStateOf(-1) }
    var manual by rememberSaveable { mutableStateOf(false) }
    var helpOpen by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var cancelConfirm by remember { mutableStateOf(false) }
    val busy = state.busy || waiting
    val deviceReady = devices.any { it.id == selectedDevice }
    LaunchedEffect(devices) { if (devices.size == 1) selectedDevice = devices.first().id }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Eyebrow("PRIMA INSTALLAZIONE · USB OTG")
        DisplayTitle("Installa sul robot")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("1 · Scheda" to selectedBoard.isNotEmpty(), "2 · Cavo USB" to deviceReady, "3 · Scrittura" to (state.busy || state.completed)).forEach { (label, done) ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height(5.dp).background(if (done) Night else PaperLine, RoundedCornerShape(3.dp)))
                Text(label, fontSize = 12.sp, fontWeight = if (done) FontWeight.Bold else FontWeight.SemiBold, color = if (done) InkText else MutedPaper)
            }
        }
    }
    Row(Modifier.fillMaxWidth().background(Color(0xFFFBE3DF), RoundedCornerShape(14.dp)).border(1.5.dp, Alert, RoundedCornerShape(14.dp)).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(EcoIcons.Warning, null, Modifier.size(22.dp), tint = AlertDark)
        Text(buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Togli alimentazione ai motori") }
            append(" prima di collegare la scheda al telefono.")
        }, fontSize = 14.sp, lineHeight = 20.sp)
    }
    if (!model.supported) Text("Questo telefono non dichiara il supporto USB host. Puoi guidare un robot già pronto o installare il firmware da un altro dispositivo.",
        color = AlertDark, fontWeight = FontWeight.SemiBold)

    StepTitle("1 · Quale scheda monta il robot?")
    Text("Il cavo USB riconosce il chip, ma non il driver dei motori: sceglilo tu.", color = MutedPaper, fontSize = 14.sp)
    robotBoards.forEach { board ->
        val selected = selectedBoard == board.id
        Surface(selected = selected, onClick = { selectedBoard = board.id }, enabled = !busy, shape = RoundedCornerShape(14.dp),
            color = if (selected) Color(0xFFFFF4D6) else Card, border = BorderStroke(2.dp, if (selected) Night else PaperLine),
            modifier = Modifier.fillMaxWidth().semantics { role = Role.RadioButton }) {
            Row(Modifier.padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected, onClick = null, enabled = !busy, modifier = Modifier.padding(8.dp),
                    colors = RadioButtonDefaults.colors(selectedColor = Night, unselectedColor = Color(0xFF8A93A3)))
                Column(Modifier.padding(start = 4.dp)) {
                    Text(board.title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(board.detail, color = MutedPaper, fontSize = 13.sp)
                }
            }
        }
    }

    StepTitle("2 · Collega il cavo")
    if (devices.isEmpty()) Surface(color = Card, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.5.dp, PaperLine)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(EcoIcons.Usb, null, Modifier.size(24.dp), tint = MutedPaper)
            Column {
                Text("Nessuna scheda rilevata", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("Usa un cavo dati e un adattatore OTG; su alcuni telefoni occorre attivare OTG nelle impostazioni.", color = MutedPaper, fontSize = 13.sp)
            }
        }
    }
    devices.forEach { device ->
        val selected = selectedDevice == device.id
        Surface(selected = selected, onClick = { selectedDevice = device.id }, enabled = !busy, shape = RoundedCornerShape(14.dp),
            color = if (selected) Night else Card, contentColor = if (selected) OnNight else InkText,
            border = if (selected) null else BorderStroke(1.5.dp, PaperLine), modifier = Modifier.fillMaxWidth().semantics { role = Role.RadioButton }) {
            Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(if (selected) Gold else PaperShade, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(EcoIcons.Usb, null, Modifier.size(22.dp), tint = Night)
                }
                Text(device.label, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                if (selected) Icon(EcoIcons.Check, null, Modifier.size(22.dp), tint = Gold)
            }
        }
    }
    LineButton("Cerca scheda USB", onClick = model::scan, enabled = !busy, modifier = Modifier.fillMaxWidth())
    Surface(color = Card, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.5.dp, PaperLine)) {
        Column {
            Surface(onClick = { helpOpen = !helpOpen }, color = Color.Transparent) {
                Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Problemi di collegamento?", Modifier.weight(1f), color = Armor, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Icon(if (helpOpen || manual) EcoIcons.ChevronDown else EcoIcons.Chevron, null, Modifier.size(18.dp), tint = Armor)
                }
            }
            if (helpOpen || manual) Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Se il collegamento automatico fallisce: tieni FLASH/BOOT, premi e rilascia RESET, poi rilascia FLASH. Su ESP-12E serve un adattatore USB seriale a 3,3 V e il cablaggio di avvio corretto.",
                    color = MutedPaper, fontSize = 13.5.sp, lineHeight = 19.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(manual, { manual = it }, enabled = !busy, colors = CheckboxDefaults.colors(checkedColor = Night))
                    Text("Ho attivato BOOT manualmente", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    StepTitle("3 · Scrittura")
    Surface(color = Card, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.5.dp, if (state.busy) Night else PaperLine)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (waiting) "Conferma l’accesso USB nella finestra di Android" else state.message, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                if (state.busy) Text("${state.progress}%", fontFamily = Condensed, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
                else if (state.completed) Box(Modifier.size(30.dp).background(Night, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(EcoIcons.Check, null, Modifier.size(16.dp), tint = Gold)
                }
            }
            if (state.busy) {
                LinearProgressIndicator(progress = { state.progress / 100f }, modifier = Modifier.fillMaxWidth().height(12.dp),
                    color = Armor, trackColor = PaperShade, strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {})
                Text("Non scollegare il cavo e tieni l’app aperta fino al termine.", color = MutedPaper, fontSize = 13.sp)
            }
            if (message.isNotEmpty()) Text(message, color = AlertDark, fontWeight = FontWeight.SemiBold)
        }
    }

    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (state.completed) GoldButton("Passa alla guida", onClick = onGuide, onPaper = true, modifier = Modifier.fillMaxWidth())
        else GoldButton("Installa firmware", onClick = { confirm = true }, onPaper = true, modifier = Modifier.fillMaxWidth(),
            enabled = model.supported && !busy && selectedBoard.isNotEmpty() && deviceReady)
        if (state.busy) TextButton(onClick = { cancelConfirm = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Interrompi installazione", color = AlertDark, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
        TextButton(onClick = onBack, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text("Torna alla scelta iniziale", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = if (busy) MutedPaper else Armor)
        }
    }
    if(confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Installare il firmware?", fontFamily = Condensed, fontWeight = FontWeight.ExtraBold) },
        text = { Text("Scheda: ${robotBoards.first { it.id == selectedBoard }.title}. Firmware e impostazioni del robot saranno sostituiti. Tieni i motori senza alimentazione, l’app aperta e il cavo USB collegato fino al termine.") },
        confirmButton = { TextButton(onClick = { confirm = false; model.install(selectedDevice, selectedBoard, manual) }) { Text("Installa") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Annulla") } })
    if(cancelConfirm) AlertDialog(onDismissRequest = { cancelConfirm = false }, title = { Text("Interrompere la scrittura?", fontFamily = Condensed, fontWeight = FontWeight.ExtraBold) },
        text = { Text("Il robot potrebbe non avviarsi finché non ripeti l’installazione via USB.") },
        confirmButton = { TextButton(onClick = { cancelConfirm = false; UsbInstaller.cancel() }) { Text("Interrompi") } },
        dismissButton = { TextButton(onClick = { cancelConfirm = false }) { Text("Continua installazione") } })
}

@Composable private fun StepTitle(text: String) {
    Text(text.uppercase(), Modifier.padding(top = 8.dp).semantics { heading(); contentDescription = text },
        fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 24.sp)
}
