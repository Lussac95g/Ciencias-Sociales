package com.isaac.mouseremoto

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppQosSettings
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.annotation.TargetApi
import java.text.Normalizer
import java.util.concurrent.Executors

/**
 * El celular se presenta ante la PC como un mouse + teclado Bluetooth (perfil HID).
 * No necesita ningún programa en la PC. Requiere Android 9 o superior
 * (algunas marcas desactivan este perfil; en ese caso usar Wi-Fi).
 */
@SuppressLint("MissingPermission")
@TargetApi(Build.VERSION_CODES.P)
class BtHidController(
    private val ctx: Context,
    /** true = se presenta solo como mouse; false = mouse + teclado. */
    val mouseOnly: Boolean,
    private val onStatus: (String) -> Unit
) : RemoteController {

    companion object {
        const val BT_NAME = "Mouse Remoto"
    }

    private val prefs = ctx.getSharedPreferences("mouse_remoto", Context.MODE_PRIVATE)

    private val main = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor()
    private val adapter: BluetoothAdapter? =
        ctx.getSystemService(BluetoothManager::class.java)?.adapter

    @Volatile private var hid: BluetoothHidDevice? = null
    @Volatile private var host: BluetoothDevice? = null
    private var buttons = 0   // solo se toca desde 'exec'

    override val isConnected: Boolean get() = host != null

    private fun post(s: String) { main.post { onStatus(s) } }

    private fun nameOf(d: BluetoothDevice): String =
        try { d.name ?: d.address } catch (_: SecurityException) { "la PC" }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            if (registered) {
                useMouseName()
                val target = pluggedDevice ?: lastHost()
                if (target != null) {
                    post("🔵 Modo ${if (mouseOnly) "mouse" else "mouse + teclado"} activo. Conectando con ${nameOf(target)}…")
                    try { hid?.connect(target) } catch (_: Exception) { }
                } else {
                    post("🔵 Modo ${if (mouseOnly) "mouse" else "mouse + teclado"} activo. Toca Conectar para emparejar tu PC.")
                }
            } else {
                post("Modo Bluetooth detenido.")
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTING -> post("Conectando con ${nameOf(device)}…")
                BluetoothProfile.STATE_CONNECTED -> {
                    host = device
                    prefs.edit().putString("bt_host", device.address).apply()
                    post("✅ ${nameOf(device)} te reconoce como ${if (mouseOnly) "MOUSE" else "MOUSE + TECLADO"} Bluetooth")
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (host == device) host = null
                    post("Desconectado. Toca Conectar.")
                }
            }
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            val size = if (id.toInt() == HidDescriptor.ID_KEYBOARD && !mouseOnly) 8 else 4
            try { hid?.replyReport(device, type, id, ByteArray(size)) } catch (_: Exception) { }
        }
    }

    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                hid = proxy as BluetoothHidDevice
                register()
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            hid = null
            host = null
            post("Servicio Bluetooth desconectado.")
        }
    }

    init {
        val a = adapter
        if (a == null) {
            post("❌ Este celular no tiene Bluetooth.")
        } else if (!a.getProfileProxy(ctx, listener, BluetoothProfile.HID_DEVICE)) {
            post("❌ Tu celular no permite el modo mouse Bluetooth (HID). Usa Wi‑Fi.")
        } else {
            post("Activando modo Bluetooth…")
        }
    }

    private fun register() {
        try {
            val sdp = if (mouseOnly) BluetoothHidDeviceAppSdpSettings(
                BT_NAME, "Mouse Bluetooth", "Isaac",
                BluetoothHidDevice.SUBCLASS1_MOUSE, HidDescriptor.MOUSE_ONLY
            ) else BluetoothHidDeviceAppSdpSettings(
                BT_NAME, "Mouse y teclado Bluetooth", "Isaac",
                BluetoothHidDevice.SUBCLASS1_COMBO, HidDescriptor.DESCRIPTOR
            )
            // Parámetros de calidad típicos de un mouse real (mejoran la compatibilidad con Windows).
            val qos = BluetoothHidDeviceAppQosSettings(
                BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
                800, 9, 0, 11250, BluetoothHidDeviceAppQosSettings.MAX
            )
            val ok = hid?.registerApp(sdp, null, qos, exec, callback) ?: false
            if (!ok) post("❌ No se pudo activar el modo HID (¿otra app lo está usando?).")
        } catch (e: Exception) {
            post("❌ No se pudo activar el modo HID: ${e.message}")
        }
    }

    val isAdapterOn: Boolean get() = adapter?.isEnabled == true

    private fun lastHost(): BluetoothDevice? {
        val addr = prefs.getString("bt_host", null) ?: return null
        return bondedDevices().firstOrNull { it.address == addr }
    }

    /** Mientras se usa, el celular se anuncia como "Mouse Remoto"; al salir recupera su nombre. */
    private fun useMouseName() {
        try {
            val a = adapter ?: return
            val current = a.name
            if (current != null && current != BT_NAME) {
                prefs.edit().putString("bt_original_name", current).apply()
                a.setName(BT_NAME)
            }
        } catch (_: Exception) { }
    }

    private fun restoreName() {
        try {
            val original = prefs.getString("bt_original_name", null) ?: return
            val a = adapter ?: return
            if (a.name == BT_NAME) a.setName(original)
        } catch (_: Exception) { }
    }

    fun bondedDevices(): List<BluetoothDevice> =
        try { adapter?.bondedDevices?.toList() ?: emptyList() } catch (_: SecurityException) { emptyList() }

    fun deviceLabel(d: BluetoothDevice) = nameOf(d)

    fun connect(d: BluetoothDevice) {
        exec.execute {
            val ok = try { hid?.connect(d) ?: false } catch (_: Exception) { false }
            if (!ok) post("No se pudo conectar. Empareja primero desde la PC (Agregar dispositivo Bluetooth).")
        }
    }

    // ------------------- envío de reportes -------------------

    private fun mouse(dx: Int, dy: Int, wheel: Int) {
        val h = host ?: return
        val d = hid ?: return
        try {
            d.sendReport(h, HidDescriptor.ID_MOUSE,
                byteArrayOf(buttons.toByte(), dx.toByte(), dy.toByte(), wheel.toByte()))
        } catch (_: Exception) { }
    }

    private fun keyboard(mod: Int, code: Int) {
        if (mouseOnly) return
        val h = host ?: return
        val d = hid ?: return
        try {
            d.sendReport(h, HidDescriptor.ID_KEYBOARD,
                byteArrayOf(mod.toByte(), 0, code.toByte(), 0, 0, 0, 0, 0))
            Thread.sleep(10)
            d.sendReport(h, HidDescriptor.ID_KEYBOARD, ByteArray(8))
            Thread.sleep(10)
        } catch (_: Exception) { }
    }

    override fun move(dx: Int, dy: Int) = exec.execute {
        var x = dx
        var y = dy
        while (x != 0 || y != 0) {
            val sx = x.coerceIn(-127, 127)
            val sy = y.coerceIn(-127, 127)
            mouse(sx, sy, 0)
            x -= sx; y -= sy
        }
    }

    override fun buttonDown(b: Int) = exec.execute { buttons = buttons or b; mouse(0, 0, 0) }

    override fun buttonUp(b: Int) = exec.execute { buttons = buttons and b.inv(); mouse(0, 0, 0) }

    override fun click(b: Int) = exec.execute {
        buttons = buttons or b; mouse(0, 0, 0)
        Thread.sleep(20)
        buttons = buttons and b.inv(); mouse(0, 0, 0)
    }

    override fun scroll(n: Int) = exec.execute { mouse(0, 0, n.coerceIn(-127, 127)) }

    override fun key(name: String) = exec.execute {
        HidDescriptor.parseCombo(name)?.let { (m, c) -> keyboard(m, c) }
    }

    override fun typeText(t: String) = exec.execute {
        // Bluetooth escribe como teclado US: se quitan tildes (á→a, ñ→n).
        val plain = Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        for (ch in plain) HidDescriptor.charToKey(ch)?.let { (m, c) -> keyboard(m, c) }
    }

    override fun close() {
        host = null
        restoreName()
        try { hid?.unregisterApp() } catch (_: Exception) { }
        try { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid) } catch (_: Exception) { }
        hid = null
        exec.shutdown()
    }
}
