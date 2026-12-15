package com.isaac.mouseremoto

import android.os.Handler
import android.os.Looper
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.Collections
import java.util.concurrent.Executors

/**
 * Conexión por la red (Wi-Fi o hotspot) usando UDP hacia el "servidor_mouse.py" de la PC.
 * Protocolo de texto:  M|dx|dy · B|L|1 · C|R · S|n · T|texto · K|NOMBRE
 */
class WifiController : RemoteController {

    companion object {
        const val PORT = 5005
    }

    private val exec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var socket: DatagramSocket? = null
    @Volatile private var target: InetAddress? = null
    @Volatile private var connected = false

    override val isConnected: Boolean get() = connected

    /** Busca PCs con el servidor abierto en la misma red. Devuelve lista de (IP, nombre). */
    fun discover(cb: (List<Pair<String, String>>) -> Unit) {
        exec.execute {
            val found = LinkedHashMap<String, String>()
            try {
                DatagramSocket().use { s ->
                    s.broadcast = true
                    s.soTimeout = 300
                    val data = "MR_DISCOVER".toByteArray()
                    for (addr in broadcastAddresses()) {
                        try { s.send(DatagramPacket(data, data.size, addr, PORT)) } catch (_: Exception) { }
                    }
                    val buf = ByteArray(512)
                    val end = System.currentTimeMillis() + 1800
                    while (System.currentTimeMillis() < end) {
                        try {
                            val p = DatagramPacket(buf, buf.size)
                            s.receive(p)
                            val msg = String(p.data, 0, p.length, Charsets.UTF_8)
                            val ip = p.address?.hostAddress
                            if (msg.startsWith("MR_HERE") && ip != null) {
                                found[ip] = msg.substringAfter("|", "PC")
                            }
                        } catch (_: SocketTimeoutException) { }
                    }
                }
            } catch (_: Exception) { }
            val list = found.map { Pair(it.key, it.value) }
            main.post { cb(list) }
        }
    }

    private fun broadcastAddresses(): List<InetAddress> {
        val list = mutableListOf(InetAddress.getByName("255.255.255.255"))
        try {
            for (ni in Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp || ni.isLoopback) continue
                for (ia in ni.interfaceAddresses) {
                    ia.broadcast?.let { list.add(it) }
                }
            }
        } catch (_: Exception) { }
        return list.distinct()
    }

    /** Se empareja con la PC usando el PIN que muestra el servidor. */
    fun pair(ip: String, pin: String, cb: (Boolean, String) -> Unit) {
        exec.execute {
            var ok = false
            var msg = ""
            try {
                connected = false
                socket?.close()
                val addr = InetAddress.getByName(ip.trim())
                val s = DatagramSocket()
                s.soTimeout = 2500
                val d = "PAIR|${pin.trim()}".toByteArray()
                s.send(DatagramPacket(d, d.size, addr, PORT))
                val buf = ByteArray(512)
                val p = DatagramPacket(buf, buf.size)
                s.receive(p)
                val r = String(p.data, 0, p.length, Charsets.UTF_8)
                if (r.startsWith("OK")) {
                    socket = s; target = addr; connected = true; ok = true
                    msg = "✅ Conectado por Wi‑Fi a ${r.substringAfter("|", "la PC")}"
                } else {
                    s.close()
                    msg = "❌ PIN incorrecto. Revisa el PIN que muestra la PC."
                }
            } catch (e: SocketTimeoutException) {
                msg = "❌ La PC no responde. ¿Está abierto el servidor y ambos en la misma red?"
            } catch (e: Exception) {
                msg = "❌ Error: ${e.message}"
            }
            val fOk = ok
            val fMsg = msg
            main.post { cb(fOk, fMsg) }
        }
    }

    private fun send(m: String) {
        if (!connected) return
        val s = socket ?: return
        val t = target ?: return
        exec.execute {
            try {
                val d = m.toByteArray(Charsets.UTF_8)
                s.send(DatagramPacket(d, d.size, t, PORT))
            } catch (_: Exception) { }
        }
    }

    private fun letter(b: Int) = when (b) { Btn.RIGHT -> "R"; Btn.MIDDLE -> "M"; else -> "L" }

    override fun move(dx: Int, dy: Int) = send("M|$dx|$dy")
    override fun buttonDown(b: Int) = send("B|${letter(b)}|1")
    override fun buttonUp(b: Int) = send("B|${letter(b)}|0")
    override fun click(b: Int) = send("C|${letter(b)}")
    override fun scroll(n: Int) = send("S|$n")
    override fun typeText(t: String) = send("T|$t")
    override fun key(name: String) = send("K|$name")

    override fun close() {
        connected = false
        try { socket?.close() } catch (_: Exception) { }
        socket = null
    }
}
