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
                private var active: Network? = null

                override fun onAvailable(network: Network) {
                    active = network
                    state.value = NetworkAvailability.CONNECTED
                }

                override fun onLost(network: Network) {
                    if (active == null || active == network) {
                        active = null
                        state.value = NetworkAvailability.OFFLINE
                    }
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    capabilities: NetworkCapabilities,
                ) {
                    // Синхронный запрос внутри системного обработчика может вернуть устаревшие данные
                    if (active == network) state.value = capabilities.availability()
                }
            },
        )
    }

    override fun isConnected(): Boolean = manager?.activeNetwork != null

    override fun observe() = state

    private fun current(): NetworkAvailability {
        val network = manager?.activeNetwork ?: return NetworkAvailability.OFFLINE
        return manager.getNetworkCapabilities(network)?.availability() ?: NetworkAvailability.CONNECTED
    }
}

private fun NetworkCapabilities.availability(): NetworkAvailability =
    if (hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) NetworkAvailability.VALIDATED else NetworkAvailability.CONNECTED
