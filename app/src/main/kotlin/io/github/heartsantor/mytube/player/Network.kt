package io.github.heartsantor.mytube.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import android.net.Network as AndroidNetwork

/**
 * @param metered every megabyte may cost money
 * @param mobile through the phone network, and not through the Wi-Fi of another phone
 * @param validated Android has reached the internet through it
 */
internal data class Connection(val network: AndroidNetwork, val metered: Boolean, val mobile: Boolean, val validated: Boolean)

class Network internal constructor(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    internal val connection: Connection?
        get() {
            val network = manager.activeNetwork ?: return null
            return manager.getNetworkCapabilities(network)?.let { connection(network, it) }
        }

    val isMetered get() = manager.isActiveNetworkMetered

    /** Whether videos use mobile data that may cost money. Without a connection it stays as it was. */
    val mobileData: Flow<Boolean> get() = connections.filterNotNull().map { it.mobile && it.metered }.distinctUntilChanged()

    private fun connection(network: AndroidNetwork, capabilities: NetworkCapabilities) = Connection(
        network = network,
        metered = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
        mobile = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
        validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
    )

    /** Starts with the present connection. Null while there is none. */
    internal val connections: Flow<Connection?> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: AndroidNetwork, capabilities: NetworkCapabilities) {
                trySend(connection(network, capabilities))
            }

            override fun onLost(network: AndroidNetwork) {
                trySend(null)
            }
        }
        send(connection)
        manager.registerDefaultNetworkCallback(callback)
        awaitClose { manager.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    /** Waits for another network, or until the present one works again. */
    internal suspend fun awaitNewConnection() {
        val old = connection
        var gone = old?.validated != true
        connections.first { new ->
            if (new?.validated != true) gone = true
            new != null && (new.network != old?.network || (gone && new.validated))
        }
    }
}
