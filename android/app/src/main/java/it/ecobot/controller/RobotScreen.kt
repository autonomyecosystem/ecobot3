package it.ecobot.controller

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt

internal val Green = Color(0xFF00F5A0)
internal val Ink = Color(0xFF070D12)
internal val Panel = Color(0xFF111E27)
internal val Muted = Color(0xFF9BB4C3)
internal val Red = Color(0xFFFF5367)
internal val palette = darkColorScheme(primary=Green, onPrimary=Ink, background=Ink, surface=Panel,
    onBackground=Color(0xFFE8F5F0), onSurface=Color(0xFFE8F5F0), secondary=Color(0xFF60D9FA),
    secondaryContainer=Color(0xFF15433F), onSecondaryContainer=Green, error=Red)

@Composable
fun EcobotApp(model: RobotViewModel, connect: (Boolean) -> Unit, wifiSettings: () -> Unit, startScreen: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableIntStateOf(0) }
    var connectionOpen by rememberSaveable { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf("") }
    val configuration=LocalConfiguration.current
    val landscape=configuration.screenWidthDp>configuration.screenHeightDp
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(model::selectFirmware) }
    MaterialTheme(colorScheme=palette) {
        Scaffold(containerColor=Ink, topBar={
            Column(Modifier.statusBarsPadding().padding(horizontal=16.dp,vertical=6.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("E3",color=Green,fontWeight=FontWeight.Black,fontSize=25.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("ECOBOT / CONTROL",color=Muted,fontFamily=FontFamily.Monospace,fontSize=10.sp)
                        Text(state.name,fontSize=20.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                    TextButton(onClick={model.halt();connectionOpen=true},enabled=!state.uploading,
                        modifier=Modifier.semantics{contentDescription="Connessione Wi-Fi"}) { Text("Wi-Fi") }
                }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(if(state.ready)Green else Red,CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(state.status,Modifier.weight(1f),fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    if(state.ready) Text("${state.rtt} ms",color=Green,fontSize=12.sp,fontFamily=FontFamily.Monospace)
                    else if(state.connected && !state.uploading) TextButton(onClick={model.takeControl()},contentPadding=PaddingValues(horizontal=8.dp)) { Text("Riprendi controllo",fontSize=12.sp) }
                }
                if(state.message.isNotEmpty()) Text(state.message,color=Muted,fontSize=12.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
            }
        }, bottomBar={
            val stopButton: @Composable (Modifier)->Unit = { modifier ->
                Button(onClick={model.halt(force=true)}, modifier=modifier.height(52.dp),
                    enabled=state.connected && !state.uploading,
                    colors=ButtonDefaults.buttonColors(containerColor=Red,contentColor=Ink),shape=RoundedCornerShape(14.dp)) {
                    Text("STOP",fontWeight=FontWeight.Black,fontSize=22.sp,letterSpacing=3.sp)
                    if(!landscape) { Spacer(Modifier.width(16.dp)); Text("Arresta il robot") }
                }
            }
            if(landscape) Row(Modifier.background(Ink).navigationBarsPadding().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                stopButton(Modifier.weight(1f))
                listOf("Torretta e guida","Parametri","Sistema").forEachIndexed { index,title ->
                    TextButton(onClick={if(page!=index)model.halt(reacquire=state.ready);page=index},modifier=Modifier.weight(1f).height(52.dp)) {
                        Text(title,fontSize=12.sp,color=if(page==index)Green else Muted)
                    }
                }
            } else Column(Modifier.background(Ink).navigationBarsPadding().padding(horizontal=16.dp)) {
                stopButton(Modifier.fillMaxWidth())
                NavigationBar(containerColor=Ink,tonalElevation=0.dp,windowInsets=WindowInsets(0,0,0,0)) {
                    listOf("Torretta e guida","Parametri","Sistema").forEachIndexed { index,title ->
                        NavigationBarItem(selected=page==index,onClick={ if(page!=index) model.halt(reacquire=state.ready);page=index },
                            icon={Text(listOf("⊕","≡","⚙")[index],fontSize=24.sp)}, label={Text(title,maxLines=1,fontSize=11.sp)})
                    }
                }
            }
        }) { insets ->
            if(page==0) {
                // No scroll modifier anywhere in the driving screen: fingers belong to the controls.
                ControlDeck(state,model::move,{model.halt(reacquire=true)},model::servo,model::action,
                    Modifier.padding(insets).fillMaxSize().padding(horizontal=16.dp,vertical=8.dp))
            } else Column(Modifier.padding(insets).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement=Arrangement.spacedBy(18.dp)) {
                if(page==1) {
                    PageTitle("Parametri di guida", "Le impostazioni vengono salvate nel robot.")
                    DriveSettings(state,model::saveDrive)
                } else {
                    PageTitle("Sistema", "Nome, riavvio e manutenzione del robot.")
                    var name by remember(state.name) { mutableStateOf(state.name) }
                    OutlinedTextField(name,{name=it},label={Text("Nome del robot / Wi-Fi")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedButton(onClick={model.rename(name)},enabled=state.ready,modifier=Modifier.fillMaxWidth()){Text("Salva nome e riconnetti")}
                    OutlinedButton(onClick={confirmation="reboot"},enabled=state.ready,modifier=Modifier.fillMaxWidth()){Text("Riavvia robot")}
                    HorizontalDivider(color=Muted.copy(alpha=.2f))
                    Text("Firmware",fontSize=22.sp,fontWeight=FontWeight.Bold)
                    OutlinedButton(onClick=startScreen,enabled=!state.uploading,modifier=Modifier.fillMaxWidth()){Text("Installazione iniziale via USB")}
                    Text("${state.board.ifEmpty { "Collega il robot per conoscere la scheda" }}  ${state.version}",color=Muted)
                    Text("Scegli il file .bin della tua scheda. Tieni il robot acceso e l’app aperta fino al termine.",color=Muted)
                    OutlinedButton(onClick={picker.launch(arrayOf("application/octet-stream","*/*"))},enabled=state.connected && !state.uploading,modifier=Modifier.fillMaxWidth()){Text("Seleziona firmware locale")}
                    if(state.firmwareName.isNotEmpty()) Text("${state.firmwareName} • ${state.firmwareBytes / 1024} KB",color=Green)
                    Button(onClick={confirmation="ota"},enabled=state.ready && !state.uploading && state.firmwareName.isNotEmpty(),modifier=Modifier.fillMaxWidth()){Text("Aggiorna firmware")}
                    if(state.uploading) { LinearProgressIndicator(progress={state.progress/100f},modifier=Modifier.fillMaxWidth());Text("Invio ${state.progress}% • attendo conferma del robot") }
                    HorizontalDivider(color=Muted.copy(alpha=.2f))
                    Text("Privacy",fontWeight=FontWeight.Bold)
                    Text("L’app comunica soltanto con il robot via Wi-Fi o USB. Non contiene account, pubblicità o statistiche d’uso. Memorizza sul telefono l’ultimo nome Wi-Fi; il firmware selezionato resta nella cache locale. I permessi Wi-Fi servono alla connessione, non alla geolocalizzazione. Il firmware USB è incluso nell’app.",color=Muted,fontSize=14.sp)
                    Text("ECOBOT-3 • app ${BuildConfig.VERSION_NAME}",color=Muted,fontFamily=FontFamily.Monospace,fontSize=12.sp)
                }
            }
        }
        if(connectionOpen) AlertDialog(onDismissRequest={connectionOpen=false},title={Text("Connessione al robot")},
            text={Column(Modifier.heightIn(max=440.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(state.status)
                if(state.message.isNotEmpty())Text(state.message,color=Muted)
                if(!state.connected) {
                    Text("Accendi il robot e inserisci il nome della sua rete Wi-Fi. Funziona anche senza Internet.",color=Muted)
                    OutlinedTextField(state.ssid,model::editSsid,label={Text("Rete Wi-Fi del robot")},singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!state.connecting)
                    Button(onClick={connect(false)},enabled=!state.connecting && state.ssid.isNotBlank(),modifier=Modifier.fillMaxWidth()) {
                        Text(if(state.connecting)"Connessione in corso…" else "Collega il robot")
                    }
                    TextButton(onClick=wifiSettings){Text("Apri impostazioni Wi-Fi")}
                    OutlinedButton(onClick={connect(true)},enabled=!state.connecting,modifier=Modifier.fillMaxWidth()){Text("Sono già collegato al Wi-Fi del robot")}
                    Text("Su Android 10–12 può essere necessario attivare la posizione per la richiesta Wi-Fi.",color=Muted,fontSize=12.sp)
                    if(state.connecting)TextButton(onClick=model::disconnect){Text("Annulla connessione")}
                } else {
                    Text(state.ssid,color=Green)
                    if(!state.ready)Button(onClick={model.takeControl()}){Text("Riprendi controllo")}
                    TextButton(onClick=model::disconnect){Text("Disconnetti")}
                }
            }},confirmButton={TextButton(onClick={connectionOpen=false}){Text("Torna ai comandi")}})
        if(confirmation.isNotEmpty()) AlertDialog(onDismissRequest={confirmation=""},
            title={Text(if(confirmation=="ota")"Aggiornare il firmware?" else "Riavviare il robot?")},
            text={Text(if(confirmation=="ota")"Scheda: ${state.board}. I motori saranno fermati. Mantieni alimentato il robot e lascia aperta l’app." else "Il robot si fermerà e dovrai riconnetterti al suo Wi-Fi.")},
            confirmButton={TextButton(onClick={if(confirmation=="ota")model.upload() else model.reboot();confirmation=""}){Text("Conferma")}},
            dismissButton={TextButton(onClick={confirmation=""}){Text("Annulla")}})
    }
}

@Composable private fun PageTitle(title: String, subtitle: String) {
    Column(verticalArrangement=Arrangement.spacedBy(6.dp)) { Text(title,fontSize=26.sp,fontWeight=FontWeight.Bold);Text(subtitle,color=Muted) }
}

/** Fits both pads and all four actions within the available area, without any scroll container. */
@Composable
internal fun ControlDeck(state: RobotState, move: (Int,Int)->Unit, release: ()->Unit,
                         servo: (Int,Int)->Unit, action: (Int)->Unit, modifier: Modifier=Modifier) {
    BoxWithConstraints(modifier.testTag("control-deck")) {
        val wide = maxWidth >= 480.dp
        Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text("Guida",fontSize=18.sp,fontWeight=FontWeight.Bold,color=Green)
                    ControlPad(state.ready,false,state.pan,state.tilt,move,release,Modifier.weight(1f).fillMaxWidth())
                    Text("Rilascia per fermarti",fontSize=11.sp,color=Muted,maxLines=1)
                    if(!wide)Spacer(Modifier.height(48.dp))
                }
                Column(Modifier.weight(1f).fillMaxHeight(),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text("Torretta",fontSize=18.sp,fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.secondary)
                    ControlPad(state.ready,true,state.pan,state.tilt,
                        {x,y->servo(((x+100)*.9f).roundToInt(),((100-y)*.9f).roundToInt())},{},Modifier.weight(1f).fillMaxWidth())
                    Text("${state.pan}° pan · ${state.tilt}° tilt",fontSize=11.sp,color=Muted,maxLines=1)
                    if(!wide)TextButton(onClick={servo(90,90)},enabled=state.ready,modifier=Modifier.height(48.dp)){Text("Centra torretta",fontSize=12.sp)}
                }
            }
            val labels=listOf("Cannone","Sirena","Luci","Infrarossi")
            val columns=if(wide)4 else 2
            for(row in 0 until 4/columns) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                for(column in 0 until columns) {
                    val index=row*columns+column
                    OutlinedButton(onClick={action(index+1)},modifier=Modifier.weight(1f).height(48.dp),
                        contentPadding=PaddingValues(horizontal=8.dp),
                        enabled=state.ready && !(state.debugSerial && index>=2) && !(state.actions[index] && index!=2),shape=RoundedCornerShape(12.dp)) {
                        Text(labels[index]+if(state.actions[index])" • ON" else "",maxLines=1,fontSize=13.sp)
                    }
                }
                if(wide)OutlinedButton(onClick={servo(90,90)},enabled=state.ready,modifier=Modifier.weight(1.2f).height(48.dp),contentPadding=PaddingValues(horizontal=4.dp)) { Text("Centra torretta",fontSize=12.sp,maxLines=1) }
            }
        }
    }
}

@Composable
private fun ControlPad(enabled: Boolean, turret: Boolean, pan: Int, tilt: Int,
                       move: (Int,Int)->Unit, release: ()->Unit, modifier: Modifier) {
    var drivePosition by remember { mutableStateOf(Offset.Zero) }
    val latestMove by rememberUpdatedState(move)
    val latestRelease by rememberUpdatedState(release)
    val position=if(turret)Offset((pan-90)/90f,(tilt-90)/90f) else drivePosition
    BoxWithConstraints(modifier,contentAlignment=Alignment.Center) {
        val side=minOf(maxWidth,maxHeight,320.dp)
        Canvas(Modifier.size(side).testTag(if(turret)"turret-pad" else "drive-pad")
            .semantics { contentDescription=if(turret)"Controllo torretta: trascina per orientare" else "Joystick di guida: trascina per muovere, rilascia per fermare";if(!enabled)disabled() }
            .pointerInput(enabled) {
                if(!enabled)return@pointerInput
                awaitEachGesture {
                    val down=awaitFirstDown();down.consume()
                    val center=Offset(size.width/2f,size.height/2f)
                    val radius=(minOf(size.width,size.height)*.38f).coerceAtLeast(1f)
                    fun update(point: Offset) {
                        var delta=(point-center)/radius
                        if(turret)delta=Offset(delta.x.coerceIn(-1f,1f),delta.y.coerceIn(-1f,1f))
                        else if(delta.getDistance()>1)delta/=delta.getDistance()
                        if(!turret)drivePosition=delta
                        latestMove((delta.x*100).roundToInt(),(-delta.y*100).roundToInt())
                    }
                    try {
                        update(down.position)
                        while(true) {
                            val event=awaitPointerEvent()
                            val pointer=event.changes.firstOrNull{it.id==down.id} ?: break
                            if(!pointer.pressed) { pointer.consume();break }
                            update(pointer.position);pointer.consume()
                        }
                    } finally { if(!turret)drivePosition=Offset.Zero;latestRelease() }
                }
            }) {
            val center=Offset(size.width/2,size.height/2);val radius=size.minDimension*.38f
            val accent=if(turret)Color(0xFF60D9FA) else Green
            val color=if(enabled)accent else Muted.copy(alpha=.4f)
            drawCircle(Panel,radius*1.23f,center)
            if(turret)drawRect(color.copy(alpha=.2f),center-Offset(radius,radius),androidx.compose.ui.geometry.Size(radius*2,radius*2),style=Stroke(2.dp.toPx()))
            else drawCircle(color.copy(alpha=.2f),radius,center,style=Stroke(2.dp.toPx()))
            drawCircle(color.copy(alpha=.12f),radius*.55f,center,style=Stroke(1.dp.toPx()))
            drawLine(color.copy(alpha=.2f),center-Offset(radius,0f),center+Offset(radius,0f),1.dp.toPx())
            drawLine(color.copy(alpha=.2f),center-Offset(0f,radius),center+Offset(0f,radius),1.dp.toPx())
            val point=center+position*radius
            drawLine(color.copy(alpha=.6f),center,point,2.dp.toPx())
            drawCircle(color.copy(alpha=.12f),radius*.28f,point)
            drawCircle(color,radius*.23f,point,style=Stroke(2.dp.toPx()))
            drawCircle(color,3.dp.toPx(),point)
        }
    }
}

private data class DriveField(val key: String,val title: String,val hint: String,val min: Float,val max: Float,val default: String,val integer: Boolean=true)
private val driveFields=listOf(
    DriveField("pwmMin","Spinta minima","0–200 • spinta per avviare i motori",0f,200f,"35"),
    DriveField("deadZone","Zona neutra","0–50 • sensibilità vicino al centro",0f,50f,"8"),
    DriveField("expo","Curva joystick","0,5–3 • progressività della risposta",.5f,3f,"1.8",false),
    DriveField("turnMix","Sterzata","0,1–1 • intensità delle curve",.1f,1f,"0.85",false),
    DriveField("spinBand","Rotazione sul posto","0–0,5 • ampiezza della zona di rotazione",0f,.5f,"0",false),
    DriveField("slewRate","Accelerazione","600–3000 • rapidità di variazione della spinta",600f,3000f,"1100"),
    DriveField("brakeZero","Pausa inversione","0–50 ms • pausa prima di invertire",0f,50f,"8"),
    DriveField("wifiChannel","Canale Wi-Fi","1–13 • il cambio richiede una riconnessione",1f,13f,"6")
)

@Composable private fun DriveSettings(state: RobotState, save: (Map<String,String>)->Unit) {
    var values by remember(state.drive) { mutableStateOf(state.drive) }
    var error by remember { mutableStateOf("") }
    driveFields.forEach { field ->
        OutlinedTextField(values[field.key].orEmpty(),{values=values+(field.key to it)},label={Text(field.title)},
            supportingText={Text(field.hint)},singleLine=true,enabled=state.ready,
            keyboardOptions=KeyboardOptions(keyboardType=if(field.integer)KeyboardType.Number else KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
    }
    listOf("invertLeft" to "Inverti motore sinistro","invertRight" to "Inverti motore destro","invertSteering" to "Inverti sterzo").forEach { (key,label) ->
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(label,Modifier.weight(1f));Switch(values[key]=="true",{values=values+(key to it.toString())},enabled=state.ready)
        }
    }
    if(error.isNotEmpty())Text(error,color=Red)
    Button(onClick={
        val invalid=driveFields.firstOrNull{ field -> val raw=values[field.key].orEmpty().replace(',','.');val n=raw.toFloatOrNull()
            n==null || !n.isFinite() || n<field.min || n>field.max || field.integer && raw.toIntOrNull()==null }
        if(invalid!=null)error="Verifica ${invalid.title.lowercase()}" else {error="";save(values.mapValues{it.value.replace(',','.')})}
    },enabled=state.ready && values.isNotEmpty(),modifier=Modifier.fillMaxWidth()){Text("Salva parametri")}
    TextButton(onClick={values=driveFields.associate{it.key to it.default}+mapOf("invertLeft" to "false","invertRight" to "false","invertSteering" to "false")},enabled=state.ready){Text("Ripristina valori predefiniti nel modulo")}
}
