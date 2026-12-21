package com.chrisclark.plexbook.connectivity

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.chrisclark.plexbook.platform.NetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

class AndroidNetworkMonitor(
    context: Context
) : NetworkMonitor {

    companion object {
        private val OFFLINE_DEBOUNCE = 450.milliseconds
    }

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var offlineDebounceJob: Job? = null

    private val _isOnline = MutableStateFlow(checkCurrentConnectivity())
    override val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            updateConnectivity(checkCurrentConnectivity())
        }

        override fun onLost(network: Network) {
            updateConnectivity(checkCurrentConnectivity())
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            updateConnectivity(hasInternet || checkCurrentConnectivity())
        }
    }

    init {
        runCatching {
            connectivityManager.registerDefaultNetworkCallback(callback)
        }
    }

    private fun updateConnectivity(currentlyOnline: Boolean) {
        if (currentlyOnline) {
            offlineDebounceJob?.cancel()
            offlineDebounceJob = null
            _isOnline.value = true
        } else {
            if (!_isOnline.value || offlineDebounceJob?.isActive == true) return
            offlineDebounceJob = scope.launch {
                delay(OFFLINE_DEBOUNCE)
                val stillOffline = !checkCurrentConnectivity()
                if (stillOffline) {
                    _isOnline.value = false
                }
            }
        }
    }

    private fun checkCurrentConnectivity(): Boolean {
        val activeNetwork = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
