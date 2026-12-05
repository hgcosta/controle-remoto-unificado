package br.com.controleunificado.net

import br.com.controleunificado.samsung.SamsungTvController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.Collections

fun isPortOpen(host: String, port: Int, timeoutMs: Int): Boolean = try {
    Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs); true }
} catch (_: Exception) {
    false
}

fun localIpv4(): String? = try {
    Collections.list(NetworkInterface.getNetworkInterfaces())
        .filter { it.isUp && !it.isLoopback }
        .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
        .flatMap { Collections.list(it.inetAddresses) }
        .filterIsInstance<Inet4Address>()
        .firstOrNull { it.isSiteLocalAddress }
        ?.hostAddress
} catch (_: Exception) {
    null
}

/** Varre a sub-rede /24 do Wi-Fi atrás de TVs Samsung (porta 8001) e Fire TVs (DIAL 8009 ou ADB 5555). */
object NetworkScanner {
    enum class Type { FIRE_TV, SAMSUNG }

    data class Found(val ip: String, val type: Type, val name: String)

    suspend fun scan(): List<Found> = withContext(Dispatchers.IO) {
        val ip = localIpv4() ?: return@withContext emptyList()
        val prefix = ip.substringBeforeLast('.')
        val semaphore = Semaphore(48)
        coroutineScope {
            (1..254).map { i ->
                async { semaphore.withPermit { probe("$prefix.$i") } }
            }.awaitAll().flatten()
        }
    }

    private fun probe(host: String): List<Found> {
        val found = mutableListOf<Found>()
        if (isPortOpen(host, 8001, 400)) {
            SamsungTvController.fetchInfo(host)?.let { found += Found(host, Type.SAMSUNG, it.name) }
        }
        if (isPortOpen(host, 8009, 400) && isFireTvDial(host)) {
            found += Found(host, Type.FIRE_TV, "Fire TV")
        } else if (isPortOpen(host, 5555, 400)) {
            found += Found(host, Type.FIRE_TV, "Fire TV (ADB ativo)")
        }
        return found
    }

    /** O serviço DIAL do Fire TV conhece o app "FireTVRemote" (outros aparelhos na 8009 não). */
    private fun isFireTvDial(host: String): Boolean = try {
        val conn = java.net.URL("http://$host:8009/apps/FireTVRemote").openConnection() as java.net.HttpURLConnection
        conn.connectTimeout = 800
        conn.readTimeout = 1200
        try {
            conn.responseCode == 200 &&
                conn.inputStream.bufferedReader().use { it.readText() }.contains("FireTVRemote")
        } finally {
            conn.disconnect()
        }
    } catch (_: Exception) {
        false
    }
}

/** Wake-on-LAN: liga a TV Samsung a partir do standby (exige "Ligar com celular" ativado na TV). */
object WakeOnLan {
    fun send(mac: String, localIp: String?) {
        val macBytes = mac.split(':', '-')
            .map { it.trim().toInt(16).toByte() }
            .toByteArray()
        require(macBytes.size == 6) { "MAC inválido" }

        val packet = ByteArray(6 + 16 * 6)
        for (i in 0 until 6) packet[i] = 0xFF.toByte()
        for (i in 0 until 16) macBytes.copyInto(packet, 6 + i * 6)

        val targets = buildList {
            add("255.255.255.255")
            localIp?.let { add(it.substringBeforeLast('.') + ".255") }
        }
        DatagramSocket().use { socket ->
            socket.broadcast = true
            repeat(3) {
                for (t in targets) for (port in listOf(9, 7)) {
                    socket.send(DatagramPacket(packet, packet.size, InetAddress.getByName(t), port))
                }
            }
        }
    }
}
