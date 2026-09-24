package it.ecobot.controller

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean

data class RobotState(
    val ssid: String = "", val name: String = "ECOBOT-3", val status: String = "Collega il robot",
    val connected: Boolean = false, val ready: Boolean = false, val connecting: Boolean = false,
    val rtt: Long = 0, val board: String = "", val version: String = "", val otaMaxBytes: Int = 0,
    val debugSerial: Boolean = false, val pan: Int = 90, val tilt: Int = 90,
    val actions: List<Boolean> = List(4) { false }, val drive: Map<String, String> = emptyMap(),
    val uploading: Boolean = false, val progress: Int = 0, val firmwareName: String = "",
    val firmwareBytes: Long = 0, val message: String = ""
)

class RobotViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("connection", 0)
    private val mutable = MutableStateFlow(RobotState(ssid = preferences.getString("ssid", "").orEmpty()))
    val state = mutable.asStateFlow()
    private val network = RobotNetwork(application)
    private var api: RobotHttp? = null
    private val session = ControlSession()
    private val cid = (SecureRandom().nextInt().toLong() and 0xffffffffL).coerceAtLeast(1).toString(16)
    private val requests = Mutex()
    private var foreground = true
    private var desired = 0 to 0
    private var lastSent = 0L
    private var lastPoint = 0 to 0
    private var desiredServo: Pair<Int, Int>? = null
    private var lastServoSent = 0L
    private var maintenance = false
    private var stopping = false
    private var uploadJob: Job? = null
    private val uploadCancelled = AtomicBoolean(false)
    private var firmware: File? = null
    private var connectionEpoch = 0
    private var disconnectJob: Job? = null

    init {
        viewModelScope.launch {
            var nextPoll = 0L
            while (true) {
                delay(80)
                if (!foreground || !session.owned || stopping || maintenance) continue
                val now = SystemClock.elapsedRealtime()
                if (desired != lastPoint || now - lastSent >= if (desired == (0 to 0)) 1000 else 300) {
                    sendPoint()
                }
                if (desiredServo != null && now - lastServoSent >= 120) sendServo()
                if (now >= nextPoll && desired == (0 to 0) && session.owned) {
                    nextPoll = now + 2500
                    runCatching { requests.withLock { refreshActions() } }
                }
            }
        }
    }

    fun editSsid(value: String) { mutable.update { it.copy(ssid = value) } }
    fun message(value: String) { mutable.update { it.copy(message = value) } }
    private fun url(path: String, sid: String = session.sid) =
        path + (if ('?' in path) "&" else "?") + "cid=$cid&sid=$sid"
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")

    fun connect(manual: Boolean = false) {
        if (mutable.value.connecting || mutable.value.uploading) return
        disconnectJob?.cancel()
        val epoch = ++connectionEpoch
        session.invalidate(); desired = 0 to 0; desiredServo = null
        mutable.update { it.copy(connecting = true, ready = false, connected = false, message = "", status = "Richiesta Wi-Fi…") }
        runCatching {
            network.connect(mutable.value.ssid.trim(), manual, available = { selected ->
                viewModelScope.launch {
                    if (epoch != connectionEpoch) return@launch
                    val client = RobotHttp(selected)
                    api = client
                    val generation = session.generation
                    try {
                        requests.withLock {
                            val info = JSONObject(client.get("/getinfo").requireSuccess())
                            check(info.getInt("protocol") == 2) { "Aggiorna il firmware del robot prima di usare l’app" }
                            if (generation != session.generation || epoch != connectionEpoch) return@withLock
                            preferences.edit().putString("ssid", info.getString("ssid")).apply()
                            mutable.update { it.copy(connected = true, connecting = false, ssid = info.getString("ssid"),
                                board = info.getString("board"), version = info.getString("version"),
                                otaMaxBytes = info.getInt("otaMaxBytes"), debugSerial = info.optBoolean("debugSerial")) }
                            if (foreground) acquire()
                            refreshSettings()
                        }
                    } catch (e: Exception) { if (epoch == connectionEpoch) fail(e) }
                }
            }, lost = { reason -> viewModelScope.launch {
                if (epoch != connectionEpoch) return@launch
                session.invalidate(); desired = 0 to 0; desiredServo = null; api = null
                mutable.update { it.copy(connected = false, ready = false, connecting = false, status = "Disconnesso", message = reason) }
                uploadCancelled.set(true)
            } })
        }.onFailure { fail(it) }
    }

    private suspend fun acquire() {
        val client = api ?: return
        val generation = session.generation
        val reply = client.get(url("/lock"))
        if (session.acquire(reply, generation) && foreground) {
            mutable.update { it.copy(ready = true, status = "Pronto alla guida", rtt = reply.rttMs, message = "") }
            lastSent = 0L
        }
    }

    fun takeControl() = operation { acquire() }
    fun move(x: Int, y: Int) { if (state.value.ready && !stopping && foreground) desired = x.coerceIn(-100,100) to y.coerceIn(-100,100) }

    private suspend fun sendPoint() {
        requests.withLock {
            if (!session.owned || stopping || maintenance || !foreground) return
            val client = api ?: return
            val generation = session.generation
            val point = desired; val seq = session.next()
            lastPoint = point; lastSent = SystemClock.elapsedRealtime()
            try {
                val reply = client.get(url("/jsData.html?x=${point.first}&y=${point.second}&seq=$seq"))
                if (generation != session.generation) return
                check(session.accepts(reply, seq, point == (0 to 0), generation)) { "Collegamento lento o comando non confermato. Premi Riprendi controllo." }
                mutable.update { it.copy(rtt = reply.rttMs) }
            } catch (e: Exception) { if (generation == session.generation) { halt(); fail(e) } }
        }
    }

    /** Independent request: STOP bypasses the ordinary command queue. Old sid is invalidated by firmware. */
    fun halt(reacquire: Boolean = false, force: Boolean = false) {
        desiredServo = null
        desired = 0 to 0; lastPoint = desired
        val owned = session.owned; session.invalidate()
        val generation = session.generation; val client = api
        mutable.update { it.copy(ready = false, status = "Arrestato") }
        if ((!owned && !force) || client == null) return
        stopping = true
        viewModelScope.launch {
            try {
                client.get("/S").requireSuccess()
                if (reacquire && foreground && generation == session.generation) requests.withLock { acquire() }
            } catch (e: Exception) { if (generation == session.generation) fail(e) }
            finally { stopping = false }
        }
    }

    fun foreground(value: Boolean) {
        foreground = value
        if (!value) {
            uploadCancelled.set(true)
            halt()
        }
        // Return with controls stopped. The user explicitly resumes control.
    }

    fun disconnect() {
        val epoch = ++connectionEpoch
        disconnectJob?.cancel()
        halt(); uploadCancelled.set(true)
        mutable.update { it.copy(connecting = false, status = "Disconnessione…") }
        disconnectJob = viewModelScope.launch { delay(1300)
            if (epoch != connectionEpoch) return@launch
            network.close(); api = null
            mutable.update { it.copy(connected = false, connecting = false, ready = false, status = "Disconnesso") }
        }
    }

    private fun operation(block: suspend () -> Unit) {
        val generation = session.generation
        viewModelScope.launch {
            try { requests.withLock { if (generation == session.generation) block() } }
            catch (e: Exception) { if (generation == session.generation) fail(e) }
        }
    }
    private suspend fun command(path: String): String {
        check(session.owned && foreground && !maintenance && !stopping) { "Premi Riprendi controllo" }
        return (api ?: error("Robot non collegato")).get(url(path)).requireSuccess()
    }

    fun servo(pan: Int, tilt: Int) {
        if (!state.value.ready || !foreground || stopping || maintenance) return
        val target = pan.coerceIn(0,180) to tilt.coerceIn(0,180)
        desiredServo = target
        mutable.update { it.copy(pan = target.first, tilt = target.second) }
    }
    private suspend fun sendServo() {
        requests.withLock {
            if (!session.owned || stopping || maintenance || !foreground) return
            val target = desiredServo ?: return
            desiredServo = null
            lastServoSent = SystemClock.elapsedRealtime()
            val generation = session.generation
            try { command("/servo?pan=${target.first}&tilt=${target.second}") }
            catch(e: Exception) { if(generation == session.generation) fail(e) }
        }
    }
    fun action(number: Int) = operation { command("/action?type=$number"); refreshActions() }
    private suspend fun refreshActions() {
        val data = JSONObject((api ?: return).get("/getstates").requireSuccess())
        mutable.update { it.copy(actions = (1..4).map { n -> data.optBoolean("f$n") }) }
    }
    private suspend fun refreshSettings() {
        val client = api ?: return
        val name = JSONObject(client.get("/getname").requireSuccess()).getString("name")
        val drive = JSONObject(client.get("/getdrive").requireSuccess())
        val servo = JSONObject(client.get("/getservo").requireSuccess())
        mutable.update { it.copy(name = name, drive = drive.keys().asSequence().associateWith { key -> drive.get(key).toString() },
            pan = servo.getInt("pan"), tilt = servo.getInt("tilt")) }
        refreshActions()
    }
    fun saveDrive(values: Map<String,String>) = operation {
        desired = 0 to 0
        val query = values.entries.joinToString("&") { (key, value) -> "${encode(key)}=${encode(if(value=="true") "1" else if(value=="false") "0" else value)}" }
        val result = command("/savedrive?$query")
        if (result.contains("CH_CHANGED")) { session.invalidate(); mutable.update { it.copy(ready=false, message="Canale cambiato. Ricollega il robot.") } }
        else { refreshSettings(); message("Impostazioni salvate nel robot") }
    }
    fun rename(name: String) = operation {
        require(name.length in 1..32 && name.all { it.isLetterOrDigit() && it.code < 128 || it in " -_." }) { "Usa 1–32 caratteri: lettere, numeri, spazio, trattino, punto" }
        desired = 0 to 0; command("/rename?name=${encode(name)}")
        session.invalidate(); preferences.edit().putString("ssid", name).apply()
        mutable.update { it.copy(ssid=name, ready=false, message="Nome salvato. Ricollega il Wi-Fi $name.") }
    }
    fun reboot() = operation {
        desired = 0 to 0; command("/reboot"); session.invalidate()
        mutable.update { it.copy(ready=false, message="Robot in riavvio. Ricollega il Wi-Fi.") }
    }

    fun selectFirmware(uri: Uri) {
        viewModelScope.launch {
            try {
                val limit = state.value.otaMaxBytes
                check(limit > 0) { "Collega prima il robot" }
                val output = withContext(Dispatchers.IO) {
                    val file = File.createTempFile("firmware-", ".bin", getApplication<Application>().cacheDir)
                    try {
                        getApplication<Application>().contentResolver.openInputStream(uri).use { stream ->
                            checkNotNull(stream) { "File non leggibile" }
                            file.outputStream().use { target ->
                                val buffer = ByteArray(8192); var bytes = 0
                                while (true) { val n = stream.read(buffer); if(n < 0) break
                                    bytes += n; check(bytes <= limit) { "Firmware troppo grande" }; target.write(buffer,0,n) }
                            }
                        }
                        check(file.length() >= 32 && file.inputStream().use { it.read() } == 0xe9) { "Il file non è un firmware ESP8266 valido" }
                        file
                    } catch(e: Exception) { file.delete(); throw e }
                }
                firmware?.delete(); firmware = output
                mutable.update { it.copy(firmwareName=uri.lastPathSegment?.substringAfterLast('/') ?: "firmware.bin", firmwareBytes=output.length(), message="Firmware selezionato. Verifica che sia per ${it.board}.") }
            } catch (e: Exception) { message(e.message ?: "File non valido") }
        }
    }

    fun upload() {
        val file = firmware ?: return
        if (maintenance || stopping) return
        uploadJob = viewModelScope.launch {
            try {
                requests.withLock {
                    check(session.owned && foreground) { "Premi Riprendi controllo" }
                    val client = api ?: error("Robot non collegato")
                    val generation = session.generation
                    val uploadUrl = url("/update")
                    desired = 0 to 0
                    uploadCancelled.set(false)
                    client.get(url("/otaon")).requireSuccess()
                    check(foreground && session.owned && generation == session.generation && !uploadCancelled.get()) { "Aggiornamento annullato prima dell’invio" }
                    maintenance = true
                    mutable.update { it.copy(uploading=true, ready=false, progress=0, message="Aggiornamento in corso. Mantieni aperta l’app.") }
                    client.upload(uploadUrl, file, uploadCancelled) { progress -> mutable.update { it.copy(progress=progress) } }.requireSuccess()
                    message("Aggiornamento completato. Attendi il riavvio e ricollega il robot.")
                }
            } catch (e: Exception) { message("Aggiornamento non confermato: ${e.message}. Ricollega il robot e verifica la versione.") }
            finally { maintenance=false; session.invalidate(); mutable.update { it.copy(uploading=false,ready=false) } }
        }
    }

    private fun fail(error: Throwable) {
        if (error is CancellationException) throw error
        halt()
        desired = 0 to 0
        mutable.update { it.copy(ready=false,connecting=false,status="Controllo non disponibile",message=error.message ?: "Robot non raggiungibile") }
    }
    override fun onCleared() { uploadCancelled.set(true); network.close(); firmware?.delete(); super.onCleared() }
}
