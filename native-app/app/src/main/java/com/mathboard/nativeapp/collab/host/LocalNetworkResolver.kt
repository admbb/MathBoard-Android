package com.mathboard.nativeapp.collab.host

import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

internal data class LocalAddress(val interfaceName: String, val address: String, val priority: Int)

internal object LocalNetworkResolver {
    fun priority(name: String, ip: Inet4Address): Int? {
        if (ip.isLoopbackAddress || ip.isLinkLocalAddress || !ip.isSiteLocalAddress) return null
        val n = name.lowercase()
        return when {
            n.startsWith("wlan") -> 0
            listOf("ap", "swlan", "rndis", "usb").any(n::startsWith) -> 1
            else -> 2
        }
    }

    fun addresses(): List<LocalAddress> = Collections.list(NetworkInterface.getNetworkInterfaces()).flatMap { network ->
        if (!network.isUp || network.isLoopback) emptyList() else Collections.list(network.inetAddresses)
            .filterIsInstance<Inet4Address>()
            .mapNotNull { ip -> priority(network.name, ip)?.let { LocalAddress(network.name, ip.hostAddress ?: return@mapNotNull null, it) } }
    }.distinctBy { it.address }.sortedWith(compareBy(LocalAddress::priority, LocalAddress::interfaceName, LocalAddress::address))
}
