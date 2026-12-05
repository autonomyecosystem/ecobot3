package it.ecobot.controller.usb

import android.content.Context
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.os.PowerManager
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

data class InstallState(val busy: Boolean = false, val completed: Boolean = false, val progress: Int = 0,
                        val message: String = "Collega la scheda con un cavo dati USB OTG.")

/**
 * Writes the firmware while the app stays open. It lives at process level, so rotating
 * the screen or recreating the Activity does not interrupt the transfer. There is no
 * foreground service: the screen stays on (FLAG_KEEP_SCREEN_ON) and the user is asked to
 * keep the app open; an interrupted write is recovered by repeating the USB installation.
 */
object UsbInstaller {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutable = MutableStateFlow(InstallState())
    val state = mutable.asStateFlow()
    private val cancelled = AtomicBoolean(false)
    private val running = AtomicBoolean(false)

    fun cancel() { cancelled.set(true) }

    fun start(context: Context, board: String, deviceId: Int, manual: Boolean) {
        if (!running.compareAndSet(false, true)) return
        val app = context.applicationContext
        cancelled.set(false)
        mutable.value = InstallState(busy = true, message = "Verifica del firmware incluso…")
        // A partial wake lock keeps the CPU running if the display dims; it needs no Play declaration.
        val wakeLock = app.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ECOBOT:UsbFlash").apply { acquire(10 * 60 * 1000L) }
        scope.launch {
            var port: UsbSerialPort? = null
            var connection: UsbDeviceConnection? = null
            try {
                val bundle = FirmwareBundle(app.assets)
                val image = bundle.image(board)
                val stub = bundle.stub()
                val manager = app.getSystemService(UsbManager::class.java)
                val driver = UsbSerialProber.getDefaultProber().findAllDrivers(manager).singleOrNull { it.device.deviceId == deviceId }
                    ?: error("Scheda USB scollegata o non supportata")
                check(manager.hasPermission(driver.device)) { "Accesso USB non autorizzato" }
                connection = manager.openDevice(driver.device) ?: error("Impossibile aprire la porta USB")
                val serialPort = driver.ports.firstOrNull() ?: error("Porta seriale non disponibile")
                port = serialPort
                serialPort.open(connection)
                serialPort.setParameters(115200, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
                val serial = object : SerialLink {
                    override fun read(buffer: ByteArray, timeoutMs: Int) = serialPort.read(buffer, timeoutMs)
                    override fun write(data: ByteArray, timeoutMs: Int) { serialPort.write(data, timeoutMs) }
                    override fun dtr(value: Boolean) { serialPort.dtr = value }
                    override fun rts(value: Boolean) { serialPort.rts = value }
                    override fun close() { serialPort.close() }
                }
                val flasher = Esp8266Flasher(serial, cancelled::get, { message, progress ->
                    mutable.value = InstallState(busy = true, progress = progress, message = message)
                })
                flasher.connect(manual)
                flasher.loadStub(stub)
                val capacity = flasher.flashCapacity()
                flasher.flash(image, capacity)
                mutable.value = InstallState(completed = true, progress = 100,
                    message = "Firmware installato e verificato. Scollega l’USB, alimenta il robot e passa alla guida.")
            } catch (e: Exception) {
                mutable.value = InstallState(message = "Installazione non completata: ${e.message ?: "collegamento USB interrotto"}. Puoi riprovare via USB.")
            } finally {
                runCatching { port?.close() }
                runCatching { connection?.close() }
                if (wakeLock.isHeld) wakeLock.release()
                running.set(false)
            }
        }
    }
}
