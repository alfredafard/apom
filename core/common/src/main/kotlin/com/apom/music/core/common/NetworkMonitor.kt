package com.apom.music.core.common

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NetworkMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _isOnline = MutableStateFlow(checkCurrentlyOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    val isOnlineFlow: Flow<Boolean> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val online = checkCurrentlyOnline()
                _isOnline.value = online
                trySend(online)
            }

            override fun onLost(network: Network) {
                val online = checkCurrentlyOnline()
                _isOnline.value = online
                trySend(online)
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                val online = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                _isOnline.value = online
                trySend(online)
            }
        }

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        connectivityManager.registerNetworkCallback(request, callback)
        val initial = checkCurrentlyOnline()
        _isOnline.value = initial
        trySend(initial)

        awaitClose {
            runCatching { connectivityManager.unregisterNetworkCallback(callback) }
        }
    }.distinctUntilChanged()

    private fun checkCurrentlyOnline(): Boolean {
        val active = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}

sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Error(val message: String, val cause: Throwable? = null) : AppResult<Nothing>
}

fun formatDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "0:00"
    val totalSeconds = durationMs / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    val hours = minutes / 60L
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes % 60L, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

/**
 * Generates a clean APOM deep link (apom://track/<id>?title=...&artist=...)
 * without any bulky artwork URL parameter.
 */
fun buildApomTrackLink(
    trackId: String,
    title: String,
    artist: String,
): String {
    val enc = { s: String -> java.net.URLEncoder.encode(s, java.nio.charset.StandardCharsets.UTF_8.name()) }
    return buildString {
        append("apom://track/")
        append(enc(trackId))
        append("?title=").append(enc(title))
        append("&artist=").append(enc(artist))
    }
}

/**
 * Generates a direct shareable link using either APOM deep link or Deezer track URL.
 */
fun buildTrackShareLink(
    trackId: String,
    title: String,
    artist: String,
    useDeezerLink: Boolean,
): String {
    val numericId = trackId.removePrefix("dz_").takeIf { trackId.startsWith("dz_") && it.all(Char::isDigit) }
    return if (useDeezerLink && numericId != null) {
        "https://www.deezer.com/track/$numericId"
    } else {
        buildApomTrackLink(trackId, title, artist)
    }
}
