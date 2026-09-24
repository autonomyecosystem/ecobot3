package it.ecobot.controller.usb

import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import com.hoho.android.usbserial.driver.UsbSerialProber
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UsbChoice(val id: Int, val label: String)
class UsbInstallViewModel(application: Application) : AndroidViewModel(application) {
    private val manager = application.getSystemService(UsbManager::class.java)
    private val mutableDevices = MutableStateFlow<List<UsbChoice>>(emptyList())
    val devices = mutableDevices.asStateFlow()
    private val mutableMessage = MutableStateFlow("")
    val message = mutableMessage.asStateFlow()
    private val mutableWaiting = MutableStateFlow(false)
    val waiting = mutableWaiting.asStateFlow()
    val supported = application.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
    private val action = "${application.packageName}.USB_PERMISSION"
    private data class Request(val device: Int, val board: String, val manual: Boolean)
    private var pending: Request? = null
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != action) { scan(); return }
            val request = pending ?: return
            pending = null
            mutableWaiting.value = false
            // Check the real permission rather than trusting extras supplied in a broadcast.
            val device = manager.deviceList.values.firstOrNull { it.deviceId == request.device }
            if (device != null && manager.hasPermission(device)) start(request)
            else mutableMessage.value = "Permesso USB negato o scheda scollegata. Ricollega e riprova."
        }
    }
    init {
        ContextCompat.registerReceiver(application, receiver, IntentFilter(action).apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED); addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        scan()
    }
    fun scan() {
        mutableDevices.value = UsbSerialProber.getDefaultProber().findAllDrivers(manager).map {
            UsbChoice(it.device.deviceId, "${it.device.productName ?: "USB seriale"} · %04X:%04X".format(it.device.vendorId, it.device.productId))
        }
    }
    fun install(deviceId: Int, board: String, manual: Boolean) {
        if (UsbInstallService.state.value.busy || pending != null) return
        mutableMessage.value = ""
        runCatching {
            require(robotBoards.any { it.id == board }) { "Seleziona la scheda" }
            val device = manager.deviceList.values.firstOrNull { it.deviceId == deviceId } ?: error("Collega prima la scheda USB")
            val request = Request(deviceId, board, manual)
            if (manager.hasPermission(device)) start(request)
            else {
                pending = request; mutableWaiting.value = true
                val intent = PendingIntent.getBroadcast(getApplication(), 41, Intent(action).setPackage(getApplication<Application>().packageName),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                manager.requestPermission(device, intent)
            }
        }.onFailure { pending = null; mutableWaiting.value = false; mutableMessage.value = it.message.orEmpty() }
    }
    private fun start(request: Request) {
        runCatching {
            ContextCompat.startForegroundService(getApplication(), Intent(getApplication(), UsbInstallService::class.java)
                .putExtra("board", request.board).putExtra("device", request.device).putExtra("manual", request.manual))
        }.onFailure { mutableMessage.value = "Riapri l’app e riprova: ${it.message}" }
    }
    override fun onCleared() { getApplication<Application>().unregisterReceiver(receiver); super.onCleared() }
}
