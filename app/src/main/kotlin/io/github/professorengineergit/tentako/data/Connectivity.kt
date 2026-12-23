package io.github.professorengineergit.tentako.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** online, and whether metered */
class Connectivity(context: Context) {
    data class Status(val online: Boolean, val unmetered: Boolean)

    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val current = MutableStateFlow(read())
    val state: StateFlow<Status> = current.asStateFlow()

    init {
        manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                current.value = status(caps)
            }

            override fun onLost(network: Network) {
                // asking the system in here can still answer with the lost one. A replacement announces itself above
                current.value = Status(online = false, unmetered = false)
            }
        })
    }

    private fun read(): Status = manager.getNetworkCapabilities(manager.activeNetwork)?.let(::status) ?: Status(false, false)

    private fun status(caps: NetworkCapabilities) = Status(
        online = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
        unmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
    )
}
