package ru.proektor.mediahub.torrentplugin

import android.content.Context
import android.net.ConnectivityManager
import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {

    fun localIpv4(context: Context? = null): String? {
        val connectivity = context?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = connectivity?.activeNetwork
        val properties = network?.let { runCatching { connectivity.getLinkProperties(it) }.getOrNull() }
        properties?.linkAddresses?.forEach { link ->
            val address = link.address
            if (address is Inet4Address && !address.isLoopbackAddress && address.isSiteLocalAddress) {
                return address.hostAddress
            }
        }

        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return null
        var fallback: String? = null
        for (network in interfaces) {
            if (!network.isUp || network.isLoopback) continue
            for (address in network.inetAddresses) {
                if (address !is Inet4Address || address.isLoopbackAddress) continue
                val host = address.hostAddress ?: continue
                if (address.isSiteLocalAddress) return host
                if (fallback == null) fallback = host
            }
        }
        return fallback
    }
}
