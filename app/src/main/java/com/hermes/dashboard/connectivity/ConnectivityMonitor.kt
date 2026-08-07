package com.hermes.dashboard.connectivity

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.hermes.dashboard.workspace.MutationConnectivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ConnectivityStatus(
    val hasDefaultNetwork: Boolean,
    val hasInternetCapability: Boolean,
    val isValidated: Boolean,
    val isMetered: Boolean,
) {
    val canWrite: Boolean
        get() = hasDefaultNetwork && hasInternetCapability && isValidated
}

fun connectivityStatus(
    hasDefaultNetwork: Boolean,
    hasInternetCapability: Boolean,
    isValidated: Boolean,
    isMetered: Boolean,
): ConnectivityStatus = ConnectivityStatus(
    hasDefaultNetwork = hasDefaultNetwork,
    hasInternetCapability = hasInternetCapability,
    isValidated = isValidated,
    isMetered = isMetered,
)

interface ConnectivityMonitor : MutationConnectivity {
    val status: StateFlow<ConnectivityStatus>
}

class AndroidConnectivityMonitor(context: Context) : ConnectivityMonitor {
    private val manager = context.applicationContext
        .getSystemService(ConnectivityManager::class.java)
    private val mutableStatus = MutableStateFlow(currentStatus())
    private val mutableOnline = MutableStateFlow(mutableStatus.value.canWrite)

    override val status: StateFlow<ConnectivityStatus> = mutableStatus.asStateFlow()
    override val isOnline: StateFlow<Boolean> = mutableOnline.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = refresh()
        override fun onLost(network: Network) = refresh()
        override fun onUnavailable() = refresh()
        override fun onBlockedStatusChanged(network: Network, blocked: Boolean) = refresh()
    }

    init {
        manager.registerDefaultNetworkCallback(callback)
    }

    private fun refresh() {
        val current = currentStatus()
        mutableStatus.value = current
        mutableOnline.value = current.canWrite
    }

    private fun currentStatus(): ConnectivityStatus {
        val network = manager.activeNetwork
        val capabilities = network?.let(manager::getNetworkCapabilities)
        return connectivityStatus(
            hasDefaultNetwork = network != null,
            hasInternetCapability = capabilities?.hasCapability(
                NetworkCapabilities.NET_CAPABILITY_INTERNET,
            ) == true,
            isValidated = capabilities?.hasCapability(
                NetworkCapabilities.NET_CAPABILITY_VALIDATED,
            ) == true,
            isMetered = manager.isActiveNetworkMetered,
        )
    }
}
