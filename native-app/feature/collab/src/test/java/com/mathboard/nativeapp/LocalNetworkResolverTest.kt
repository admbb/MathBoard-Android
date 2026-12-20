package com.mathboard.nativeapp

import com.mathboard.nativeapp.collab.host.LocalNetworkResolver
import java.net.Inet4Address
import java.net.InetAddress
import org.junit.Assert.*
import org.junit.Test

class LocalNetworkResolverTest {
    private fun ip(s: String) = InetAddress.getByName(s) as Inet4Address
    @Test fun selectsPrivateInterfaces() {
        assertEquals(0, LocalNetworkResolver.priority("wlan0", ip("192.168.1.2")))
        assertEquals(1, LocalNetworkResolver.priority("rndis0", ip("172.20.1.1")))
        assertEquals(2, LocalNetworkResolver.priority("eth0", ip("10.0.0.1")))
        assertNull(LocalNetworkResolver.priority("wlan0", ip("127.0.0.1")))
        assertNull(LocalNetworkResolver.priority("wlan0", ip("169.254.1.2")))
        assertNull(LocalNetworkResolver.priority("wlan0", ip("100.64.1.2")))
    }
}
