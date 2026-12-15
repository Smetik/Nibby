package ru.ngknn.nibby.data.remote.http

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow

/** Один системный наблюдатель за сетью для всех чтений приложения */
internal class AndroidNetworkStatus(
    context: Context,
) : NetworkStatus {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val state = MutableStateFlow(current())

    init {
        manager?.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    state.value = current()
                }

                override fun onLost(network: Network) {
                    // Сеть могла уже смениться, поэтому проверяем текущее подключение
                    state.value = current()
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    capabilities: NetworkCapabilities,
                ) {
                    state.value = current()
                }
            },
        )
    }

    override fun isConnected(): Boolean = manager?.activeNetwork != null

    override fun observe() = state

    private fun current(): NetworkAvailability {
        val network = manager?.activeNetwork ?: return NetworkAvailability.OFFLINE
        val validated = manager.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        return if (validated) NetworkAvailability.VALIDATED else NetworkAvailability.CONNECTED
    }
}
