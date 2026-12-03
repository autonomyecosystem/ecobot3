package it.ecobot.controller

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private data class Section(val title: String, val icon: ImageVector)
private val sections = listOf(Section("Guida", EcoIcons.Drive), Section("Parametri", EcoIcons.Sliders), Section("Robot", EcoIcons.Robot))

@Composable
fun EcobotApp(model: RobotViewModel, connect: (Boolean) -> Unit, wifiSettings: () -> Unit, startScreen: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableIntStateOf(0) }
    var connectionOpen by rememberSaveable { mutableStateOf(!model.state.value.connected) }
    var confirmation by remember { mutableStateOf("") }
    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp > configuration.screenHeightDp
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(model::selectFirmware) }
    // Once the robot accepts our control the connection page has done its job.
    LaunchedEffect(state.ready) { if (state.ready) connectionOpen = false }
    BackHandler(enabled = connectionOpen) { connectionOpen = false }
    val openPage = { index: Int -> if (page != index) model.halt(reacquire = state.ready); page = index }

    if (connectionOpen) {
        EcobotTheme(paper = true) {
            ConnectScreen(state, connect, wifiSettings, model::editSsid, model::takeControl, model::disconnect, onClose = { connectionOpen = false })
        }
        return
    }
    EcobotTheme(paper = false) {
        val stopButton: @Composable (Modifier) -> Unit = { modifier ->
            StopButton(enabled = state.connected && !state.uploading, compact = landscape, onClick = { model.halt(force = true) }, modifier = modifier)
        }
        Scaffold(containerColor = Night, topBar = {
            RobotHeader(state, landscape, page, onPage = openPage, onWifi = { model.halt(); connectionOpen = true }, onTakeControl = model::takeControl)
        }, bottomBar = {
            if (!landscape) Column(Modifier.background(Night).navigationBarsPadding().padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(10.dp))
                stopButton(Modifier.fillMaxWidth())
                NavigationBar(containerColor = Night, tonalElevation = 0.dp, windowInsets = WindowInsets(0, 0, 0, 0)) {
                    sections.forEachIndexed { index, section ->
                        NavigationBarItem(selected = page == index, onClick = { openPage(index) },
                            icon = { Icon(section.icon, null, Modifier.size(24.dp)) },
                            label = { Text(section.title, maxLines = 1, fontSize = 12.sp, fontWeight = if (page == index) FontWeight.Bold else FontWeight.SemiBold) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = Gold, selectedTextColor = Gold,
                                indicatorColor = Gold.copy(alpha = .15f), unselectedIconColor = MutedNight, unselectedTextColor = MutedNight))
                    }
                }
            } else if (page != 0) Box(Modifier.background(Night).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                stopButton(Modifier.fillMaxWidth())
            }
        }) { insets ->
            if (page == 0) {
                // No scroll modifier anywhere in the driving screen: fingers belong to the controls.
                ControlDeck(state, model::move, { model.halt(reacquire = true) }, model::servo, model::action,
                    Modifier.padding(insets).fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
                    stop = if (landscape) stopButton else null)
            } else Column(Modifier.padding(insets).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (page == 1) {
                    PageTitle("Ecobot-3 · salvati nel robot", "Parametri di guida")
                    DriveSettings(state, model::saveDrive)
                } else RobotPage(state, model::rename, onReboot = { confirmation = "reboot" }, onUsb = startScreen,
                    onPick = { picker.launch(arrayOf("application/octet-stream", "*/*")) }, onUpload = { confirmation = "ota" })
            }
        }
        if (confirmation.isNotEmpty()) AlertDialog(onDismissRequest = { confirmation = "" }, containerColor = Raised,
            title = { Text(if (confirmation == "ota") "Aggiornare il firmware?" else "Riavviare il robot?", fontFamily = Condensed, fontWeight = FontWeight.ExtraBold) },
            text = { Text(if (confirmation == "ota") "Scheda: ${state.board}. I motori saranno fermati. Mantieni alimentato il robot e lascia aperta l’app." else "Il robot si fermerà e dovrai riconnetterti al suo Wi-Fi.") },
            confirmButton = { TextButton(onClick = { if (confirmation == "ota") model.upload() else model.reboot(); confirmation = "" }) { Text("Conferma") } },
            dismissButton = { TextButton(onClick = { confirmation = "" }) { Text("Annulla") } })
    }
}

@Composable
private fun RobotHeader(state: RobotState, landscape: Boolean, page: Int, onPage: (Int) -> Unit, onWifi: () -> Unit, onTakeControl: () -> Unit) {
    Column(Modifier.background(Night).statusBarsPadding().displayCutoutPadding().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SunEmblem(if (landscape) 32.dp else 38.dp)
            Column(Modifier.weight(1f)) {
                Text(state.name, fontFamily = Condensed, fontWeight = FontWeight.ExtraBold, fontSize = if (landscape) 21.sp else 24.sp,
                    lineHeight = 26.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    when {
                        state.ready -> StatusDot(Gold)
                        state.connected || state.connecting -> StatusDot(Sky)
                        else -> StatusDot(AlertSoft, hollow = true)
                    }
                    Text(state.status, Modifier.weight(1f, fill = false), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (state.ready) Text("· ${state.rtt} ms", color = MutedNight, fontSize = 11.sp, fontFamily = Mono)
                }
            }
            if (state.connected && !state.ready && !state.uploading)
                TextButton(onClick = onTakeControl, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Riprendi controllo", fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            if (landscape) sections.forEachIndexed { index, section ->
                RoundIcon(section.icon, section.title, onClick = { onPage(index) }, selected = page == index)
            }
            RoundIcon(EcoIcons.Wifi, "Connessione Wi-Fi", onClick = onWifi, enabled = !state.uploading)
        }
        if (state.message.isNotEmpty()) Text(state.message, color = MutedNight, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, description: String, onClick: () -> Unit, enabled: Boolean = true, selected: Boolean = false) {
    FilledIconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(44.dp),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = if (selected) Gold else Panel, contentColor = if (selected) Night else OnNight,
            disabledContainerColor = Panel.copy(alpha = .5f), disabledContentColor = MutedNight.copy(alpha = .5f))) {
        Icon(icon, description, Modifier.size(22.dp))
    }
}

@Composable
private fun StopButton(enabled: Boolean, compact: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Button(onClick = onClick, enabled = enabled, shape = shape, contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = modifier.padding(bottom = 5.dp).then(if (enabled) Modifier.solidShadow(StopShadow, shape) else Modifier).height(if (compact) 58.dp else 64.dp),
        colors = ButtonDefaults.buttonColors(containerColor = StopRed, contentColor = Color.White,
            disabledContainerColor = StopRed.copy(alpha = .32f), disabledContentColor = Color.White.copy(alpha = .6f))) {
        Icon(EcoIcons.Stop, null, Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Text("STOP", fontFamily = Condensed, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, letterSpacing = 3.6.sp)
        if (!compact) { Spacer(Modifier.width(14.dp)); Text("Arresta il robot", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable private fun PageTitle(eyebrow: String, title: String) {
    Column(Modifier.padding(start = 4.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Eyebrow(eyebrow.uppercase(Locale.ITALIAN)); DisplayTitle(title, size = 34)
    }
}

/** Fits both pads and all four actions within the available area, without any scroll container. */
@Composable
internal fun ControlDeck(state: RobotState, move: (Int, Int) -> Unit, release: () -> Unit,
                         servo: (Int, Int) -> Unit, action: (Int) -> Unit, modifier: Modifier = Modifier,
                         stop: (@Composable (Modifier) -> Unit)? = null) {
    BoxWithConstraints(modifier.testTag("control-deck")) {
        val portrait = maxWidth <= maxHeight
        val actionColumns = if (maxWidth >= 560.dp) 4 else 2
        val drive: @Composable (Modifier) -> Unit = { m ->
            PadPanel("GUIDA", Gold, null, m) {
                ControlPad(state.ready, false, state.pan, state.tilt, move, release, Modifier.weight(1f).fillMaxWidth())
                Text("Rilascia per fermarti", fontSize = 12.sp, color = MutedNight, maxLines = 1, modifier = Modifier.heightIn(min = 36.dp).wrapContentHeight())
            }
        }
        val turret: @Composable (Modifier) -> Unit = { m ->
            PadPanel("TORRETTA", Sky, "${state.pan}°·${state.tilt}°", m) {
                ControlPad(state.ready, true, state.pan, state.tilt,
                    { x, y -> servo(((x + 100) * .9f).roundToInt(), ((100 - y) * .9f).roundToInt()) }, {}, Modifier.weight(1f).fillMaxWidth())
                OutlinedButton(onClick = { servo(90, 90) }, enabled = state.ready, modifier = Modifier.height(36.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp), border = BorderStroke(1.dp, Sky.copy(alpha = if (state.ready) .45f else .2f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SkySoft, disabledContentColor = MutedNight.copy(alpha = .5f))) {
                    Text("Centra torretta", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
        if (portrait) Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                drive(Modifier.weight(1f).fillMaxHeight()); turret(Modifier.weight(1f).fillMaxHeight())
            }
            ActionGrid(state, action, actionColumns, Modifier.fillMaxWidth())
        } else Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            drive(Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.weight(1.05f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionGrid(state, action, 2, Modifier.weight(1f).fillMaxWidth(), fill = true)
                stop?.invoke(Modifier.fillMaxWidth())
            }
            turret(Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun PadPanel(title: String, accent: Color, value: String?, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, color = Panel, shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = accent, fontFamily = Condensed, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, letterSpacing = 1.sp)
                if (value != null) Text(value, color = MutedNight, fontFamily = Mono, fontSize = 11.sp, maxLines = 1)
            }
            content()
        }
    }
}

private data class ActionDef(val label: String, val icon: ImageVector, val toggle: Boolean)
private val actionDefs = listOf(ActionDef("Cannone", EcoIcons.Cannon, false), ActionDef("Sirena", EcoIcons.Siren, false),
    ActionDef("Luci", EcoIcons.Light, true), ActionDef("Infrarossi", EcoIcons.Infrared, false))

@Composable
private fun ActionGrid(state: RobotState, action: (Int) -> Unit, columns: Int, modifier: Modifier, fill: Boolean = false) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in 0 until 4 / columns) Row(Modifier.fillMaxWidth().then(if (fill) Modifier.weight(1f) else Modifier.height(60.dp)),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (column in 0 until columns) {
                val index = row * columns + column
                val def = actionDefs[index]
                val active = state.actions[index]
                val enabled = state.ready && !(state.debugSerial && index >= 2) && !(active && !def.toggle)
                val hint = when {
                    def.toggle && active -> "ACCESE"
                    def.toggle -> "SPENTE"
                    active -> "IN CORSO…"
                    else -> "TOCCA"
                }
                Button(onClick = { action(index + 1) }, enabled = enabled, modifier = Modifier.weight(1f).fillMaxHeight(),
                    shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 10.dp),
                    border = BorderStroke(1.5.dp, if (active) Gold else NightLine.copy(alpha = if (enabled) 1f else .5f)),
                    colors = ButtonDefaults.buttonColors(containerColor = if (active) Gold else Panel, contentColor = if (active) Night else OnNight,
                        disabledContainerColor = if (active) Gold.copy(alpha = .8f) else Panel.copy(alpha = .55f),
                        disabledContentColor = if (active) Night else OnNight.copy(alpha = .45f))) {
                    val icon: @Composable () -> Unit = {
                        Box(Modifier.size(36.dp).background(if (active) Night else Raised.copy(alpha = if (enabled) 1f else .5f), RoundedCornerShape(11.dp)),
                            contentAlignment = Alignment.Center) {
                            Icon(def.icon, null, Modifier.size(22.dp), tint = Gold.copy(alpha = if (enabled || active) 1f else .45f))
                        }
                    }
                    val label: @Composable (Alignment.Horizontal) -> Unit = { align ->
                        Column(horizontalAlignment = align) {
                            Text(def.label, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(hint, fontFamily = Mono, fontSize = 10.sp, letterSpacing = .6.sp, maxLines = 1)
                        }
                    }
                    // Landscape tiles are narrow and tall: stack the icon above the label so names stay whole.
                    if (fill) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        icon(); label(Alignment.CenterHorizontally)
                    } else {
                        icon(); Spacer(Modifier.width(10.dp)); Box(Modifier.weight(1f)) { label(Alignment.Start) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlPad(enabled: Boolean, turret: Boolean, pan: Int, tilt: Int,
                       move: (Int, Int) -> Unit, release: () -> Unit, modifier: Modifier) {
    var drivePosition by remember { mutableStateOf(Offset.Zero) }
    val latestMove by rememberUpdatedState(move)
    val latestRelease by rememberUpdatedState(release)
    val position = if (turret) Offset((pan - 90) / 90f, (tilt - 90) / 90f) else drivePosition
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight, 320.dp)
        Canvas(Modifier.size(side).testTag(if (turret) "turret-pad" else "drive-pad")
            .semantics { contentDescription = if (turret) "Controllo torretta: trascina per orientare" else "Joystick di guida: trascina per muovere, rilascia per fermare"; if (!enabled) disabled() }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(); down.consume()
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = (minOf(size.width, size.height) * .38f).coerceAtLeast(1f)
                    fun update(point: Offset) {
                        var delta = (point - center) / radius
                        if (turret) delta = Offset(delta.x.coerceIn(-1f, 1f), delta.y.coerceIn(-1f, 1f))
                        else if (delta.getDistance() > 1) delta /= delta.getDistance()
                        if (!turret) drivePosition = delta
                        latestMove((delta.x * 100).roundToInt(), (-delta.y * 100).roundToInt())
                    }
                    try {
                        update(down.position)
                        while (true) {
                            val event = awaitPointerEvent()
                            val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!pointer.pressed) { pointer.consume(); break }
                            update(pointer.position); pointer.consume()
                        }
                    } finally { if (!turret) drivePosition = Offset.Zero; latestRelease() }
                }
            }) {
            val center = Offset(size.width / 2, size.height / 2); val radius = size.minDimension * .38f
            val accent = if (enabled) (if (turret) Sky else Gold) else MutedNight.copy(alpha = .45f)
            val point = center + position * radius
            val stroke = 2.dp.toPx()
            if (turret) {
                val half = size.minDimension / 2 * .97f
                drawRoundRect(PadWell, center - Offset(half, half), Size(half * 2, half * 2), CornerRadius(half * .28f))
                drawRoundRect(accent.copy(alpha = .4f), center - Offset(radius, radius), Size(radius * 2, radius * 2), CornerRadius(radius * .16f), style = Stroke(stroke))
                drawLine(accent.copy(alpha = .18f), center - Offset(radius, 0f), center + Offset(radius, 0f), 1.5.dp.toPx())
                drawLine(accent.copy(alpha = .18f), center - Offset(0f, radius), center + Offset(0f, radius), 1.5.dp.toPx())
                val reticle = radius * .33f
                drawCircle(accent, reticle, point, style = Stroke(2.5.dp.toPx()))
                drawCircle(accent, 4.dp.toPx(), point)
                listOf(Offset(0f, -1f), Offset(0f, 1f), Offset(-1f, 0f), Offset(1f, 0f)).forEach { d ->
                    drawLine(accent, point + d * (reticle * 1.3f), point + d * (reticle * 1.85f), 2.5.dp.toPx(), StrokeCap.Round)
                }
            } else {
                drawCircle(PadWell, radius * 1.23f, center)
                drawCircle(accent.copy(alpha = .35f), radius, center, style = Stroke(stroke))
                drawCircle(accent.copy(alpha = .2f), radius * .55f, center, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 10f))))
                listOf(Offset(0f, -1f), Offset(0f, 1f), Offset(-1f, 0f), Offset(1f, 0f)).forEach { d ->
                    drawLine(accent.copy(alpha = .5f), center + d * (radius * 1.07f), center + d * (radius * 1.2f), stroke, StrokeCap.Round)
                }
                if (position != Offset.Zero) drawLine(accent.copy(alpha = .6f), center, point, 2.5.dp.toPx(), StrokeCap.Round)
                val knob = radius * .43f
                if (enabled) {
                    drawCircle(accent, knob, point)
                    drawCircle(Night.copy(alpha = .22f), knob - 2.5.dp.toPx(), point, style = Stroke(5.dp.toPx()))
                    val label = measurer.measure("3", TextStyle(color = Night, fontFamily = Condensed, fontWeight = FontWeight.ExtraBold, fontSize = (knob * .9f / density / fontScale).sp))
                    drawText(label, topLeft = point - Offset(label.size.width / 2f, label.size.height / 2f))
                } else drawCircle(accent, knob, point, style = Stroke(stroke))
            }
        }
    }
}

private data class DriveField(val key: String, val title: String, val hint: String, val min: Float, val max: Float,
                              val default: String, val step: Float = 1f, val decimals: Int = 0, val unit: String = "")
private val motorFields = listOf(
    DriveField("pwmMin", "Spinta minima", "Per far partire i motori", 0f, 200f, "35"),
    DriveField("slewRate", "Accelerazione", "Più alto = scatto più rapido", 600f, 3000f, "1100", step = 50f),
    DriveField("brakeZero", "Pausa inversione", "Prima di cambiare verso", 0f, 50f, "8", unit = " ms")
)
private val steeringFields = listOf(
    DriveField("deadZone", "Zona neutra", "Sensibilità vicino al centro", 0f, 50f, "8"),
    DriveField("expo", "Curva joystick", "Progressività della risposta", .5f, 3f, "1.8", step = .1f, decimals = 1),
    DriveField("turnMix", "Sterzata", "Intensità delle curve", .1f, 1f, "0.85", step = .05f, decimals = 2),
    DriveField("spinBand", "Rotazione sul posto", "Ampiezza della zona di rotazione", 0f, .5f, "0", step = .05f, decimals = 2)
)
private val channelField = DriveField("wifiChannel", "Canale Wi-Fi", "Il cambio richiede una nuova connessione", 1f, 13f, "6")
private val driveFields = motorFields + steeringFields + channelField
private val switches = listOf("invertLeft" to "Inverti motore sinistro", "invertRight" to "Inverti motore destro", "invertSteering" to "Inverti sterzo")
private val defaults = driveFields.associate { it.key to it.default } + switches.associate { it.first to "false" }

/** Quick profiles only fill the form: nothing reaches the robot until «Salva nel robot». */
private data class Profile(val title: String, val hint: String, val values: Map<String, String>)
private val profiles = listOf(
    Profile("Prudente", "Partenze dolci e curve larghe: ideale per i primi giri.",
        mapOf("pwmMin" to "35", "slewRate" to "700", "brakeZero" to "15", "deadZone" to "12", "expo" to "2.4", "turnMix" to "0.6", "spinBand" to "0")),
    Profile("Standard", "I valori consigliati per ECOBOT-3.", (motorFields + steeringFields).associate { it.key to it.default }),
    Profile("Sportivo", "Risposta pronta e curve strette, per piloti esperti.",
        mapOf("pwmMin" to "45", "slewRate" to "2200", "brakeZero" to "5", "deadZone" to "6", "expo" to "1.2", "turnMix" to "1", "spinBand" to "0.15"))
)

private fun DriveField.number(values: Map<String, String>): Float =
    values[key]?.replace(',', '.')?.toFloatOrNull()?.takeIf { it.isFinite() } ?: default.toFloat()
private fun DriveField.encode(value: Float): String {
    val snapped = (min + ((value - min) / step).roundToInt() * step).coerceIn(min, max)
    return if (decimals == 0) snapped.roundToInt().toString()
    else String.format(Locale.US, "%.${decimals}f", snapped).trimEnd('0').trimEnd('.')
}
private fun DriveField.display(value: Float): String =
    (if (decimals == 0) value.roundToInt().toString() else String.format(Locale.ITALIAN, "%.${decimals}f", value)) + unit
private fun DriveField.label(value: Float) = if (decimals == 0) value.roundToInt().toString() else String.format(Locale.ITALIAN, "%.${decimals}f", value)

@Composable private fun DriveSettings(state: RobotState, save: (Map<String, String>) -> Unit) {
    var values by remember(state.drive) { mutableStateOf(state.drive) }
    var error by remember { mutableStateOf("") }
    val enabled = state.ready
    val shown = defaults + values
    val profile = profiles.firstOrNull { p -> p.values.all { (key, v) -> driveFields.first { it.key == key }.let { abs(it.number(shown) - v.toFloat()) < 1e-3f } } }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 4.dp)) {
            Text("Profilo rapido", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Row(Modifier.fillMaxWidth().background(PadWell, RoundedCornerShape(16.dp)).padding(5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            profiles.forEach { p ->
                val selected = p == profile
                Button(onClick = { values = values + p.values; error = "" }, enabled = enabled, modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (selected) Gold else Color.Transparent, contentColor = if (selected) Night else SkySoft,
                        disabledContainerColor = if (selected) Gold.copy(alpha = .35f) else Color.Transparent, disabledContentColor = MutedNight.copy(alpha = .6f))) {
                    Text(p.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
                }
            }
        }
        Text(profile?.hint ?: "Valori personalizzati.", color = MutedNight, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp))
    }

    listOf("Motori" to motorFields, "Sterzo e joystick" to steeringFields).forEach { (title, fields) ->
        Surface(color = Panel, shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SectionTitle(title)
                fields.forEach { field ->
                    val value = field.number(shown)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(field.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text(field.display(value), Modifier.background(PadWell, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
                                color = if (enabled) Gold else MutedNight, fontFamily = Mono, fontSize = 14.sp)
                        }
                        Slider(value = value.coerceIn(field.min, field.max), onValueChange = { values = values + (field.key to field.encode(it)); error = "" },
                            valueRange = field.min..field.max, enabled = enabled,
                            modifier = Modifier.semantics { contentDescription = field.title },
                            colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Gold, inactiveTrackColor = PadWell,
                                disabledThumbColor = MutedNight, disabledActiveTrackColor = MutedNight.copy(alpha = .5f), disabledInactiveTrackColor = PadWell))
                        Row {
                            Text(field.hint, Modifier.weight(1f), color = MutedNight, fontSize = 12.sp)
                            Text("${field.label(field.min)}–${field.label(field.max)}", color = MutedNight, fontFamily = Mono, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }

    Surface(color = Panel, shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            SectionTitle("Direzione", modifier = Modifier.padding(bottom = 4.dp))
            switches.forEach { (key, label) ->
                HorizontalDivider(color = NightLine)
                Row(Modifier.heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Switch(shown[key] == "true", { values = values + (key to it.toString()) }, enabled = enabled,
                        modifier = Modifier.semantics { contentDescription = label },
                        colors = SwitchDefaults.colors(checkedTrackColor = Gold, checkedThumbColor = Night, uncheckedTrackColor = PadWell,
                            uncheckedThumbColor = MutedNight, uncheckedBorderColor = NightOutline))
                }
            }
        }
    }

    Surface(color = Night, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, NightOutline)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(EcoIcons.Wifi, null, Modifier.size(22.dp), tint = Sky)
            Column(Modifier.weight(1f)) {
                Text(channelField.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(channelField.hint, color = MutedNight, fontSize = 12.sp)
            }
            val channel = channelField.number(shown).roundToInt()
            StepButton("−", "Canale precedente", enabled && channel > 1) { values = values + (channelField.key to (channel - 1).toString()) }
            Text("$channel", Modifier.widthIn(min = 30.dp), color = if (enabled) Gold else MutedNight, fontFamily = Mono, fontSize = 17.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            StepButton("+", "Canale successivo", enabled && channel < 13) { values = values + (channelField.key to (channel + 1).toString()) }
        }
    }

    if (error.isNotEmpty()) Text(error, color = AlertSoft, fontWeight = FontWeight.SemiBold)
    GoldButton("Salva nel robot", enabled = enabled && values.isNotEmpty(), modifier = Modifier.fillMaxWidth(), onClick = {
        val merged = defaults + values
        val invalid = driveFields.firstOrNull { field ->
            val raw = merged[field.key].orEmpty().replace(',', '.'); val n = raw.toFloatOrNull()
            n == null || !n.isFinite() || n < field.min || n > field.max || field.decimals == 0 && raw.toIntOrNull() == null
        }
        if (invalid != null) error = "Verifica ${invalid.title.lowercase()}" else { error = ""; save(values.mapValues { it.value.replace(',', '.') }) }
    })
    TextButton(onClick = { values = defaults; error = "" }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text("Ripristina valori predefiniti", color = if (enabled) SkySoft else MutedNight.copy(alpha = .5f), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}

@Composable private fun StepButton(symbol: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(44.dp).semantics { contentDescription = description },
        shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(0.dp), border = BorderStroke(1.dp, NightLine),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = PadWell, contentColor = OnNight, disabledContentColor = MutedNight.copy(alpha = .4f))) {
        Text(symbol, fontSize = 20.sp)
    }
}

@Composable
private fun RobotPage(state: RobotState, rename: (String) -> Unit, onReboot: () -> Unit, onUsb: () -> Unit, onPick: () -> Unit, onUpload: () -> Unit) {
    PageTitle("Nome, firmware e manutenzione", "Il tuo robot")
    Surface(color = Panel, shape = RoundedCornerShape(22.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().background(Raised).padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(64.dp).background(Night, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) { Mascot(58.dp) }
                Column(Modifier.weight(1f)) {
                    Text(state.name, fontFamily = Condensed, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (state.board.isEmpty()) Text("Collega il robot per conoscere la scheda", color = SkySoft, fontSize = 13.sp)
                    else {
                        Text(state.board, color = SkySoft, fontFamily = Mono, fontSize = 12.sp)
                        if (state.version.isNotEmpty()) Text("firmware ${state.version}", color = SkySoft, fontFamily = Mono, fontSize = 12.sp)
                    }
                }
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                var name by remember(state.name) { mutableStateOf(state.name) }
                OutlinedTextField(name, { name = it }, label = { Text("Nome del robot e della sua rete Wi-Fi") }, singleLine = true,
                    textStyle = TextStyle(fontFamily = Mono, fontSize = 16.sp), modifier = Modifier.fillMaxWidth())
                LineButton("Salva nome e riconnetti", onClick = { rename(name) }, enabled = state.ready, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    Surface(color = Panel, shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Firmware", modifier = Modifier.weight(1f))
                Text("VIA WI-FI", Modifier.border(1.dp, NightOutline, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
                    color = SkySoft, fontFamily = Mono, fontSize = 10.sp, letterSpacing = .6.sp)
            }
            Text("Scegli il file .bin della tua scheda. Tieni il robot acceso e l’app aperta fino al termine.", color = MutedNight, fontSize = 14.sp)
            val pickEnabled = state.connected && !state.uploading
            Surface(onClick = onPick, enabled = pickEnabled, color = PadWell, shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.5.dp, NightOutline.copy(alpha = if (pickEnabled) 1f else .4f))) {
                Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(EcoIcons.File, null, Modifier.size(22.dp), tint = Sky.copy(alpha = if (pickEnabled) 1f else .45f))
                    Column(Modifier.weight(1f)) {
                        Text("Seleziona firmware locale", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = OnNight.copy(alpha = if (pickEnabled) 1f else .5f))
                        Text(if (state.firmwareName.isNotEmpty()) "${state.firmwareName} · ${state.firmwareBytes / 1024} KB" else "nessun file scelto",
                            color = if (state.firmwareName.isNotEmpty()) Gold else MutedNight, fontFamily = Mono, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (state.uploading) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row { Text("Invio in corso", Modifier.weight(1f), color = SkySoft, fontSize = 13.sp); Text("${state.progress}%", color = Gold, fontFamily = Mono, fontSize = 13.sp) }
                LinearProgressIndicator(progress = { state.progress / 100f }, modifier = Modifier.fillMaxWidth().height(10.dp),
                    color = Gold, trackColor = PadWell, strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {})
                Text("Attendo conferma del robot · i motori sono fermi", color = MutedNight, fontSize = 12.sp)
            }
            GoldButton("Aggiorna firmware", onClick = onUpload, enabled = state.ready && !state.uploading && state.firmwareName.isNotEmpty(), modifier = Modifier.fillMaxWidth())
        }
    }

    var privacyOpen by rememberSaveable { mutableStateOf(false) }
    Surface(color = Panel, shape = RoundedCornerShape(22.dp)) {
        Column {
            ListRow(EcoIcons.Reboot, "Riavvia robot", null, enabled = state.ready, onClick = onReboot)
            HorizontalDivider(color = NightLine)
            ListRow(EcoIcons.Download, "Installazione iniziale via USB", null, enabled = !state.uploading, onClick = onUsb)
            HorizontalDivider(color = NightLine)
            ListRow(EcoIcons.Shield, "Privacy", "Nessun account, pubblicità o statistiche", enabled = true, expanded = privacyOpen, onClick = { privacyOpen = !privacyOpen })
            if (privacyOpen) Text("L’app comunica soltanto con il robot via Wi-Fi o USB. Non contiene account, pubblicità o statistiche d’uso. Memorizza sul telefono l’ultimo nome Wi-Fi; il firmware selezionato resta nella cache locale. I permessi Wi-Fi servono alla connessione, non alla geolocalizzazione. Il firmware USB è incluso nell’app.",
                Modifier.padding(start = 52.dp, end = 16.dp, bottom = 16.dp), color = MutedNight, fontSize = 14.sp)
        }
    }
    Text("ECOBOT-3 · app ${BuildConfig.VERSION_NAME} · Robotica Creativa", Modifier.fillMaxWidth().padding(vertical = 8.dp), color = MutedNight,
        fontFamily = Mono, fontSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

@Composable
private fun ListRow(icon: ImageVector, title: String, subtitle: String?, enabled: Boolean, expanded: Boolean? = null, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, color = Color.Transparent) {
        Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val alpha = if (enabled) 1f else .45f
            Icon(icon, null, Modifier.size(22.dp), tint = Sky.copy(alpha = alpha))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = OnNight.copy(alpha = alpha))
                if (subtitle != null) Text(subtitle, color = MutedNight, fontSize = 12.sp)
            }
            Icon(if (expanded == true) EcoIcons.ChevronDown else EcoIcons.Chevron, null, Modifier.size(18.dp), tint = MutedNight.copy(alpha = alpha))
        }
    }
}
