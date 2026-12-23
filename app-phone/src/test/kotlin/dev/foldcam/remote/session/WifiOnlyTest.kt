package dev.foldcam.remote.session

import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

class WifiOnlyTest {
    private fun address(text: String) = InetAddress.getByName(text)

    @Test
    fun onlyTheWifiIpv4AddressesCount() {
        val interfaces =
            listOf(
                "lo" to listOf(address("127.0.0.1")),
                "rmnet_data0" to listOf(address("10.20.30.40")),
                "tun0" to listOf(address("10.8.0.2")),
                "wlan0" to listOf(address("fe80::1"), address("192.168.1.5")),
            )

        assertEquals(listOf(address("192.168.1.5")), wifiAddresses(interfaces))
    }

    // Port yang terbuka di jaringan seluler atau VPN bisa dicapai dari luar jaringan rumah.
    @Test
    fun aClientThatDidNotComeInOverWifiIsClosedWithoutBeingServed() {
        val server = ServerSocket(0, 2, address("127.0.0.1"))
        val stranger = Socket("127.0.0.1", server.localPort).apply { soTimeout = 2_000 }
        val watch = Socket("127.0.0.1", server.localPort)
        var asked = 0

        val accepted = server.acceptWhen { ++asked > 1 }

        assertEquals(watch.localPort, accepted.port)
        assertEquals(-1, stranger.getInputStream().read())
        listOf(accepted, watch, stranger, server).forEach { it.close() }
    }
}
