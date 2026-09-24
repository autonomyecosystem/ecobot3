package it.ecobot.controller

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier

/** Every HTTP connection uses the returned Network, even when cellular is the default. */
class RobotNetwork(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private var callback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var generation = 0

    fun connect(ssid: String, manual: Boolean, available: (Network) -> Unit, lost: (String) -> Unit) {
        close()
        val current = generation
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!manual) {
            require(ssid.isNotBlank() && ssid.toByteArray().size <= 32) { "Inserisci il nome Wi-Fi del robot (massimo 32 byte)" }
            request.setNetworkSpecifier(WifiNetworkSpecifier.Builder().setSsid(ssid).build())
        }
        val listener = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { if (current == generation) available(network) }
            override fun onLost(network: Network) { if (current == generation) lost("Wi-Fi perso. Ricollega il robot.") }
            override fun onUnavailable() { if (current == generation) lost("Connessione non riuscita. Prova dalle impostazioni Wi-Fi.") }
        }
        callback = listener
        if (manual) manager.registerNetworkCallback(request.build(), listener)
        else manager.requestNetwork(request.build(), listener, 30_000)
    }

    fun close() {
        generation++
        callback?.let { runCatching { manager.unregisterNetworkCallback(it) } }
        callback = null
    }
}
