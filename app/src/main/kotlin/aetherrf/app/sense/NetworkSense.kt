package aetherrf.app.sense

import aetherrf.core.Network
import aetherrf.core.Via
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.SystemClock
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap

/** Whether the phone has a network. A VPN such as Tailscale is none by itself: it stays up when the network under it is gone. */
class NetworkSense(context: Context, private val changed: () -> Unit = {}) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val here = ConcurrentHashMap<android.net.Network, NetworkCapabilities>()
    private var since = 0L
    @Volatile private var lostAt = -RETURNS_MS
    private var kinds = emptySet<Via>()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: android.net.Network, caps: NetworkCapabilities) { here[network] = caps; tell() }
        override fun onLost(network: android.net.Network) {
            here -= network
            if (here.isEmpty()) lostAt = SystemClock.elapsedRealtime()
            tell()
        }
    }

    /** Android calls often, for example when the signal changes. Only another kind of network is news. */
    private fun tell() {
        val now = here.values.map { via(it) ?: Via.OTHER }.toSet()
        if (now != kinds) { kinds = now; changed() }
    }

    fun start() {
        if (since != 0L) return
        since = SystemClock.elapsedRealtime()
        // A request leaves VPNs out unless it says otherwise.
        manager.registerNetworkCallback(NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), callback)
    }

    fun stop() {
        if (since == 0L) return
        since = 0
        manager.unregisterNetworkCallback(callback)
        here.clear()
        kinds = emptySet()
        lostAt = -RETURNS_MS
    }

    /** A phone that goes from Wi-Fi to mobile data has no network for a moment. That is no dead spot, so this waits a little for the next one. */
    suspend fun now(): Network {
        while (here.isEmpty() && SystemClock.elapsedRealtime() - lostAt < RETURNS_MS) delay(500)
        return look()
    }

    private fun look(): Network {
        val used = manager.activeNetwork?.let(manager::getNetworkCapabilities)
        // Right after the start Android may not have told of the networks yet, and that is not “none”.
        val settling = SystemClock.elapsedRealtime() - since < SETTLES_MS
        if (here.isEmpty() && (used == null || !settling)) return Network.None
        val via = listOfNotNull(used).plus(here.values).firstNotNullOfOrNull(::via) ?: Via.OTHER
        return Network.Has(via, used?.linkDownstreamBandwidthKbps?.takeIf { it > 0 }?.toLong())
    }

    private fun via(caps: NetworkCapabilities): Via? = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Via.WIFI
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Via.CELLULAR
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Via.WIRED
        else -> null
    }

    private companion object { 
        const val SETTLES_MS = 3_000
        const val RETURNS_MS = 10_000L
    }
}
