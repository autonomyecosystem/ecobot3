package it.ecobot.controller

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.ecobot.controller.usb.*

@Composable
fun EcobotRoot(robot: RobotViewModel, usb: UsbInstallViewModel, connect: (Boolean)->Unit, wifiSettings: ()->Unit) {
    val installation by UsbInstallService.state.collectAsStateWithLifecycle()
    var route by rememberSaveable { mutableStateOf(if(installation.busy) "install" else "start") }
    val back = { robot.disconnect(); route = "start" }
    BackHandler(enabled = route != "start") { if (!installation.busy) back() }
    MaterialTheme(colorScheme = palette) {
        when(route) {
            "guide" -> EcobotApp(robot, connect, wifiSettings, back)
            "privacy" -> PrivacyScreen(onBack = back)
            else -> Surface(color = Ink, modifier = Modifier.fillMaxSize()) {
                Column(Modifier.safeDrawingPadding().fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("E3", color = Green, fontWeight = FontWeight.Black, fontSize = 36.sp)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text("ECOBOT-3", fontWeight = FontWeight.Bold, fontSize = 24.sp)
                            Text("IL TUO ROBOT, DAL TELEFONO", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = Muted)
                        }
                    }
                    if (route == "start") {
                        Spacer(Modifier.height(24.dp))
                        Text("Il robot ha già il firmware ECOBOT?", fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold)
                        Text("Scegli come iniziare.", color = Muted, fontSize = 18.sp)
                        Surface(color = Panel, shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text("È già pronto", color = Green, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                                Text("Accendi il robot e collegati al suo Wi-Fi per guidarlo.", color = Muted)
                                Button(onClick = { route = "guide" }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                                    Text("Sì, vai alla guida")
                                }
                            }
                        }
                        Surface(color = Panel, shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text("Prima installazione", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                                Text("Installa il firmware dal telefono con un cavo USB OTG. Poi usa questa stessa app per guidare.", color = Muted)
                                OutlinedButton(onClick = { usb.scan(); route = "install" }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                                    Text("No, installa via USB")
                                }
                            }
                        }
                        Text("Funziona senza Internet. Il firmware delle tre schede supportate è già incluso.", color = Muted, fontSize = 14.sp)
                        TextButton(onClick = { route = "privacy" }) { Text("Informativa privacy") }
                    } else {
                        UsbInstaller(usb, installation, onGuide = { route = "guide" }, onBack = back)
                    }
                }
            }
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
    var confirm by remember { mutableStateOf(false) }
    var cancelConfirm by remember { mutableStateOf(false) }
    val busy = state.busy || waiting
    LaunchedEffect(devices) { if (devices.size == 1) selectedDevice = devices.first().id }
    Text("Installa sul robot", fontSize = 30.sp, fontWeight = FontWeight.Bold)
    Text("1. Togli alimentazione ai motori.\n2. Collega la scheda al telefono via USB OTG.\n3. Seleziona la scheda e installa.", color = Muted, lineHeight = 26.sp)
    if (!model.supported) Text("Questo telefono non dichiara il supporto USB host. Puoi guidare un robot già pronto o installare il firmware da un altro dispositivo.", color = Red)
    Text("Scheda del robot", fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Text("Scegli il driver motori montato sul tuo robot. La connessione USB riconosce il chip, ma non il cablaggio dei motori.", color = Muted)
    robotBoards.forEach { board ->
        Surface(onClick = { selectedBoard = board.id }, enabled = !busy, color = if(selectedBoard == board.id) Green.copy(alpha = .12f) else Panel,
            shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selectedBoard == board.id, onClick = { selectedBoard = board.id }, enabled = !busy)
                Column { Text(board.title, fontWeight = FontWeight.Bold); Text(board.detail, color = Muted, fontSize = 13.sp) }
            }
        }
    }
    Text("Collegamento USB", fontSize = 20.sp, fontWeight = FontWeight.Bold)
    if(devices.isEmpty()) Text("Nessuna scheda rilevata. Usa un cavo dati e un adattatore OTG; su alcuni telefoni occorre attivare OTG nelle impostazioni.", color = Muted)
    devices.forEach { device ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selectedDevice == device.id, onClick = { selectedDevice = device.id }, enabled = !busy)
            Text(device.label, Modifier.weight(1f))
        }
    }
    OutlinedButton(onClick = model::scan, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Cerca scheda USB") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(manual, { manual = it }, enabled = !busy)
        Text("Ho attivato BOOT manualmente", Modifier.weight(1f))
    }
    Text("Se il collegamento automatico fallisce: tieni FLASH/BOOT, premi e rilascia RESET, poi rilascia FLASH. Su ESP-12E serve un adattatore USB seriale a 3,3 V e il cablaggio di avvio corretto.", color = Muted, fontSize = 13.sp)
    Surface(color = Panel, shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if(waiting) "Conferma l’accesso USB nella finestra di Android" else state.message)
            if(state.busy) {
                LinearProgressIndicator(progress = { state.progress / 100f }, modifier = Modifier.fillMaxWidth())
                Text("${state.progress}%", color = Green, fontFamily = FontFamily.Monospace)
            }
            if(message.isNotEmpty()) Text(message, color = Red)
        }
    }
    if(state.completed) Button(onClick = onGuide, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Passa alla guida") }
    else Button(onClick = { confirm = true }, enabled = model.supported && !busy && selectedBoard.isNotEmpty() && devices.any { it.id == selectedDevice },
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Installa firmware") }
    if(state.busy) TextButton(onClick = { cancelConfirm = true }) { Text("Interrompi installazione") }
    TextButton(onClick = onBack, enabled = !busy) { Text("Torna alla scelta iniziale") }
    if(confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Installare il firmware?") },
        text = { Text("Scheda: ${robotBoards.first { it.id == selectedBoard }.title}. Firmware e impostazioni del robot saranno sostituiti. Tieni i motori senza alimentazione e non scollegare il cavo USB.") },
        confirmButton = { TextButton(onClick = { confirm = false; model.install(selectedDevice, selectedBoard, manual) }) { Text("Installa") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Annulla") } })
    if(cancelConfirm) AlertDialog(onDismissRequest = { cancelConfirm = false }, title = { Text("Interrompere la scrittura?") },
        text = { Text("Il robot potrebbe non avviarsi finché non ripeti l’installazione via USB.") },
        confirmButton = { TextButton(onClick = { cancelConfirm = false; UsbInstallService.cancel() }) { Text("Interrompi") } },
        dismissButton = { TextButton(onClick = { cancelConfirm = false }) { Text("Continua installazione") } })
}
