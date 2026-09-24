package it.ecobot.controller

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import it.ecobot.controller.usb.UsbInstallViewModel

class MainActivity : ComponentActivity() {
    private val model by lazy { ViewModelProvider(this)[RobotViewModel::class.java] }
    private val usb by lazy { ViewModelProvider(this)[UsbInstallViewModel::class.java] }
    private var manualConnection = false
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val required = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES else Manifest.permission.ACCESS_FINE_LOCATION
        if (granted[required] == true) model.connect(manualConnection)
        else model.message("Il permesso Wi-Fi è necessario per collegare il robot. Puoi abilitarlo nelle impostazioni dell’app.")
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.rgb(7, 13, 18))
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { EcobotRoot(model, usb, ::connect) { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) } }
    }
    private fun connect(manual: Boolean) {
        manualConnection = manual
        val required = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES else Manifest.permission.ACCESS_FINE_LOCATION
        if (ContextCompat.checkSelfPermission(this, required) == PackageManager.PERMISSION_GRANTED) model.connect(manual)
        else permissions.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(required) else arrayOf(required, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    override fun onStart() { super.onStart(); model.foreground(true); usb.scan() }
    override fun onStop() { model.foreground(false); super.onStop() }
}
