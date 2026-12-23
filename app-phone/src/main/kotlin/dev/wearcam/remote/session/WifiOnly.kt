package dev.wearcam.remote.session

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket

internal fun wifiAddresses(interfaces: List<Pair<String, List<InetAddress>>>): List<InetAddress> =
    interfaces.filter { it.first.startsWith("wlan") }.flatMap { it.second }.filterIsInstance<Inet4Address>()

/** Alamat Wi-Fi HP sekarang; kosong bila tidak ada atau tidak terbaca. */
internal fun currentWifiAddresses(): List<InetAddress> =
    runCatching {
        wifiAddresses(NetworkInterface.getNetworkInterfaces().toList().map { it.name to it.inetAddresses.toList() })
    }.getOrDefault(emptyList())

/** Klien yang tidak datang lewat alamat yang diizinkan [arrivedOn] langsung ditutup. */
internal fun ServerSocket.acceptWhen(arrivedOn: (InetAddress) -> Boolean): Socket {
    while (true) {
        val client = accept()
        if (arrivedOn(client.localAddress)) return client
        runCatching { client.close() }
    }
}
