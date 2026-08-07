package com.hermes.dashboard.workspace

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class AndroidMutationConnectivity(context: Context) : MutationConnectivity {
    private val manager = context.applicationContext
        .getSystemService(ConnectivityManager::class.java)
    private val mutableOnline = MutableStateFlow(currentlyOnline())

    override val isOnline: StateFlow<Boolean> = mutableOnline

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = refresh()
        override fun onLost(network: Network) = refresh()
        override fun onUnavailable() = refresh()
    }

    init {
        manager.registerDefaultNetworkCallback(callback)
    }

    private fun refresh() {
        mutableOnline.value = currentlyOnline()
    }

    private fun currentlyOnline(): Boolean {
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
