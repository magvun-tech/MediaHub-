package ru.proektor.mediahub.torrentplugin

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {

    fun localIpv4(): String? {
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
