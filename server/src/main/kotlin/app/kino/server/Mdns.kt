package app.kino.server

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface

data class LocalAddress(val nif: NetworkInterface, val address: Inet4Address, val prefix: Int) {
    fun contains(other: InetAddress): Boolean {
        val a = address.address
        val b = other.address
        if (b.size != 4) return false
        for (bit in 0 until prefix) {
            val mask = 0x80 ushr (bit % 8)
            if ((a[bit / 8].toInt() and mask) != (b[bit / 8].toInt() and mask)) return false
        }
        return true
    }
}

object LocalNetwork {
    private val ignored = listOf("rmnet", "ccmni", "dummy", "tun", "ppp", "clat", "v4-", "lo", "docker", "r_rmnet")

    /** Wi-Fi, hotspot and USB/Ethernet addresses, but not mobile data. */
    fun addresses(): List<LocalAddress> = try {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { n -> ignored.none { n.name.startsWith(it) } && n.isUp && !n.isLoopback }
            .flatMap { n ->
                n.interfaceAddresses.mapNotNull { ia ->
                    (ia.address as? Inet4Address)?.takeIf { it.isSiteLocalAddress || it.isLinkLocalAddress }
                        ?.let { LocalAddress(n, it, ia.networkPrefixLength.toInt()) }
                }
            }
    } catch (e: IOException) {
        emptyList()
    }
}

/**
 * Answers "who is kino.local?" on the local network. The address therefore stays the same,
 * even when the router gives the phone a new IP.
 */
class MdnsResponder(name: String) {
    val host = "$name.local"
    private val group = InetSocketAddress(InetAddress.getByName("224.0.0.251"), PORT)
    private var socket: MulticastSocket? = null
    private val joined = HashSet<String>()
    @Volatile private var local: List<LocalAddress> = emptyList()

    @Synchronized
    fun start(addresses: List<LocalAddress>) {
        if (socket != null) return
        val s = MulticastSocket(null)
        try {
            s.reuseAddress = true
            s.bind(InetSocketAddress(PORT))
            s.timeToLive = 255
        } catch (e: IOException) {
            s.close()
            throw e
        }
        socket = s
        update(addresses)
        Thread({ loop(s) }, "kino-mdns").apply { isDaemon = true }.start()
    }

    /** Call whenever the set of networks may have changed. */
    @Synchronized
    fun update(addresses: List<LocalAddress>) {
        val s = socket ?: return
        val old = local.map { it.address }.toSet()
        local = addresses
        val names = addresses.map { it.nif.name }.toSet()
        joined.retainAll(names)
        for (a in addresses) if (joined.add(a.nif.name)) {
            try {
                s.joinGroup(group, a.nif)
            } catch (_: IOException) { // Still joined from before, or the interface just vanished.
            }
        }
        if (addresses.map { it.address }.toSet() != old) announce(TTL)
    }

    @Synchronized
    fun stop() {
        runCatching { announce(0) }
        socket?.close()
        socket = null
        joined.clear()
        local = emptyList()
    }

    private fun announce(ttl: Int) {
        for (a in local) send(answer(0, a.address, ttl, false), a, group)
    }

    private fun loop(s: MulticastSocket) {
        val buf = ByteArray(9000)
        while (!s.isClosed) {
            val p = DatagramPacket(buf, buf.size)
            try {
                s.receive(p)
                handle(p)
            } catch (e: IOException) {
                if (s.isClosed) return
                Thread.sleep(50)
            } catch (_: RuntimeException) { // Malformed packet from somewhere on the network.
            }
        }
    }

    private fun handle(p: DatagramPacket) {
        val q = parseQuestion(p.data, p.length, host) ?: return
        val from = p.socketAddress as InetSocketAddress
        val targets = local.filter { it.contains(from.address) }.ifEmpty { local }
        for (a in targets) {
            val legacy = from.port != PORT
            val reply = answer(if (legacy) q.id else 0, a.address, if (legacy) 10 else TTL, legacy)
            send(reply, a, if (legacy) from else group)
            if (q.unicast && !legacy) send(reply, a, from)
        }
    }

    @Synchronized
    private fun send(data: ByteArray, via: LocalAddress, to: InetSocketAddress) {
        val s = socket ?: return
        try {
            s.networkInterface = via.nif
            s.send(DatagramPacket(data, data.size, to))
        } catch (_: IOException) { // Network went away; update() will announce again.
        }
    }

    internal class Question(val id: Int, val unicast: Boolean)

    internal fun answer(id: Int, address: Inet4Address, ttl: Int, legacy: Boolean): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        fun name() {
            for (label in host.split('.')) {
                val b = label.toByteArray()
                out.writeByte(b.size)
                out.write(b)
            }
            out.writeByte(0)
        }
        out.writeShort(id)
        out.writeShort(0x8400) // response, authoritative
        out.writeShort(if (legacy) 1 else 0)
        out.writeShort(1)
        out.writeShort(0)
        out.writeShort(1)
        if (legacy) {
            name()
            out.writeShort(1)
            out.writeShort(1)
        }
        val cls = if (legacy) 1 else 0x8001 // cache-flush
        name()
        out.writeShort(1)
        out.writeShort(cls)
        out.writeInt(ttl)
        out.writeShort(4)
        out.write(address.address)
        // NSEC: "there is only an A record". Without it Apple devices wait for an IPv6 answer that never comes.
        name()
        out.writeShort(47)
        out.writeShort(cls)
        out.writeInt(ttl)
        out.writeShort(host.length + 2 + 3)
        name()
        out.writeByte(0)
        out.writeByte(1)
        out.writeByte(0x40)
        return bytes.toByteArray()
    }

    internal companion object {
        const val PORT = 5353
        const val TTL = 120

        /** Returns the question if this packet asks for the address of [host]. */
        fun parseQuestion(d: ByteArray, len: Int, host: String): Question? {
            if (len < 12) return null
            fun u8(i: Int): Int { require(i < len); return d[i].toInt() and 0xff }
            fun u16(i: Int) = (u8(i) shl 8) or u8(i + 1)
            if (u16(2) and 0x8000 != 0) return null
            var pos = 12
            repeat(minOf(u16(4), 32)) {
                val name = StringBuilder()
                var i = pos
                var end = -1
                var jumps = 0
                while (true) {
                    val n = u8(i)
                    if (n == 0) { i++; break }
                    if (n and 0xc0 == 0xc0) {
                        if (end < 0) end = i + 2
                        i = ((n and 0x3f) shl 8) or u8(i + 1)
                        if (++jumps > 10) return null
                        continue
                    }
                    if (name.isNotEmpty()) name.append('.')
                    for (k in 1..n) name.append(u8(i + k).toChar())
                    i += n + 1
                }
                pos = if (end >= 0) end else i
                val type = u16(pos)
                val cls = u16(pos + 2)
                pos += 4
                if (name.toString().equals(host, true) && (type == 1 || type == 28 || type == 255) && cls and 0x7fff in setOf(1, 255)) {
                    return Question(u16(0), cls and 0x8000 != 0)
                }
            }
            return null
        }
    }
}
