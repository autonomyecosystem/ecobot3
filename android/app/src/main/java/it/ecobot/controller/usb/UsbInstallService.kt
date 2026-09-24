package it.ecobot.controller.usb

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.usb.UsbManager
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import it.ecobot.controller.MainActivity
import it.ecobot.controller.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

data class InstallState(val busy: Boolean = false, val completed: Boolean = false, val progress: Int = 0,
                        val message: String = "Collega la scheda con un cavo dati USB OTG.")

/** Owns the USB connection across Activity recreation and temporary backgrounding. */
class UsbInstallService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var running = false
    private var wakeLock: PowerManager.WakeLock? = null
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (running) return START_NOT_STICKY
        running = true
        cancelled.set(false)
        mutable.value = InstallState(busy = true, message = "Verifica del firmware incluso…")
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Installazione robot USB", NotificationManager.IMPORTANCE_LOW))
        ServiceCompat.startForeground(this, 31, notification(mutable.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        wakeLock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ECOBOT:UsbFlash").apply { acquire(10 * 60 * 1000L) }
        val board = intent?.getStringExtra("board").orEmpty()
        val deviceId = intent?.getIntExtra("device", -1) ?: -1
        val manual = intent?.getBooleanExtra("manual", false) ?: false
        scope.launch {
            var port: UsbSerialPort? = null
            var connection: android.hardware.usb.UsbDeviceConnection? = null
            try {
                val bundle = FirmwareBundle(assets)
                val image = bundle.image(board)
                val stub = bundle.stub()
                val manager = getSystemService(UsbManager::class.java)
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
                var previous = -1
                val flasher = Esp8266Flasher(serial, cancelled::get, { message, progress ->
                    mutable.value = InstallState(busy = true, progress = progress, message = message)
                    if (progress != previous) {
                        // Updating the required foreground notification needs no optional notification permission.
                        ServiceCompat.startForeground(this@UsbInstallService, 31, notification(mutable.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
                        previous = progress
                    }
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
                wakeLock?.let { if (it.isHeld) it.release() }
                wakeLock = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun notification(state: InstallState): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_robot).setContentTitle("ECOBOT-3 · installazione USB")
            .setContentText(state.message).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setProgress(100, state.progress, state.progress == 0).build()
    }
    override fun onDestroy() {
        cancelled.set(true)
        wakeLock?.let { if (it.isHeld) it.release() }
        scope.cancel()
        super.onDestroy()
    }
    companion object {
        private const val CHANNEL = "usb-installation"
        private val mutable = MutableStateFlow(InstallState())
        val state = mutable.asStateFlow()
        private val cancelled = AtomicBoolean(false)
        fun cancel() { cancelled.set(true) }
    }
}
