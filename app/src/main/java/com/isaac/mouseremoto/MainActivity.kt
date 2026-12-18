package com.isaac.mouseremoto

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.hypot
import kotlin.math.min

@SuppressLint("ClickableViewAccessibility", "MissingPermission")
class MainActivity : Activity() {

    companion object {
        private const val REQ_BT_PERMS = 10
        private const val REQ_BT_ENABLE = 11
        private const val MODE_WIFI = "wifi"
        private const val MODE_BT = "bt"
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var tvStatus: TextView
    private lateinit var btnWifi: Button
    private lateinit var btnBt: Button
    private lateinit var etText: EditText

    private val wifi = WifiController()
    private var bt: BtHidController? = null
    private var mode = MODE_WIFI

    private var sens = 1.5f
    private var remX = 0f
    private var remY = 0f
    private var scrollAcc = 0f

    private val active: RemoteController?
        get() = if (mode == MODE_WIFI) wifi else bt

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = getSharedPreferences("mouse_remoto", MODE_PRIVATE)

        tvStatus = findViewById(R.id.tvStatus)
        btnWifi = findViewById(R.id.btnWifi)
        btnBt = findViewById(R.id.btnBt)
        etText = findViewById(R.id.etText)

        btnWifi.setOnClickListener { setMode(MODE_WIFI) }
        btnBt.setOnClickListener { setMode(MODE_BT) }
        findViewById<Button>(R.id.btnConnect).setOnClickListener {
            if (mode == MODE_WIFI) wifiConnectFlow() else btConnectFlow()
        }

        setupTouchpad()
        setupButtons()
        setupKeyboard()

        val seek = findViewById<SeekBar>(R.id.seekSens)
        seek.progress = prefs.getInt("sens", 15)
        sens = 0.5f + seek.progress / 10f
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                sens = 0.5f + p / 10f
                prefs.edit().putInt("sens", p).apply()
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })

        setMode(prefs.getString("mode", MODE_WIFI) ?: MODE_WIFI)
    }

    override fun onDestroy() {
        bt?.close()
        wifi.close()
        super.onDestroy()
    }

    private fun setStatus(s: String) {
        tvStatus.text = s
    }

    private fun keyboardBlocked(): Boolean {
        if (mode == MODE_BT && bt?.mouseOnly == true) {
            setStatus("En modo \"Solo mouse\" el teclado no funciona. Cámbialo en 🔗 Conectar.")
            return true
        }
        return false
    }

    private fun needConnection(): Boolean {
        if (active?.isConnected == true) return false
        setStatus("⚠️ Aún no estás conectado. Toca 🔗 Conectar.")
        return true
    }

    // ----------------------------------------------------------- modos

    private fun setMode(m: String) {
        if (m == MODE_BT && Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            setStatus("El modo Bluetooth necesita Android 9 o superior. Usa Wi‑Fi.")
            setMode(MODE_WIFI)
            return
        }
        mode = m
        prefs.edit().putString("mode", m).apply()
        val on = ColorStateList.valueOf(Color.parseColor("#1565C0"))
        btnWifi.backgroundTintList = if (m == MODE_WIFI) on else null
        btnBt.backgroundTintList = if (m == MODE_BT) on else null

        if (m == MODE_WIFI) {
            bt?.close(); bt = null
            if (wifi.isConnected) {
                setStatus("✅ Conectado por Wi‑Fi")
            } else {
                val ip = prefs.getString("ip", null)
                val pin = prefs.getString("pin", null)
                if (ip != null && pin != null) {
                    setStatus("Reconectando con $ip…")
                    wifi.pair(ip, pin) { ok, msg ->
                        setStatus(if (ok) msg else "Modo Wi‑Fi: abre el servidor en la PC y toca 🔗 Conectar.")
                    }
                } else {
                    setStatus("Modo Wi‑Fi: abre el servidor en la PC y toca 🔗 Conectar.")
                }
            }
        } else {
            wifi.close()
            startBluetooth()
        }
    }

    private fun btPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
        else emptyArray()

    private fun startBluetooth() {
        if (bt != null) return
        val missing = btPermissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), REQ_BT_PERMS)
            return
        }
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null) {
            setStatus("❌ Este celular no tiene Bluetooth.")
            return
        }
        if (!adapter.isEnabled) {
            setStatus("Activa el Bluetooth para continuar…")
            try {
                startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_BT_ENABLE)
            } catch (_: Exception) {
                setStatus("Activa el Bluetooth en Ajustes y vuelve a tocar 🔵 Bluetooth.")
            }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            bt = BtHidController(this, prefs.getBoolean("bt_mouse_only", false)) { s -> setStatus(s) }
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (code == REQ_BT_PERMS) {
            if (results.isNotEmpty() && results.all { it == PackageManager.PERMISSION_GRANTED }) {
                startBluetooth()
            } else {
                setStatus("Sin permiso de Bluetooth. Puedes usar el modo Wi‑Fi.")
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_BT_ENABLE && mode == MODE_BT) {
            if (resultCode == RESULT_OK) startBluetooth()
            else setStatus("El Bluetooth sigue apagado.")
        }
    }

    // ----------------------------------------------------------- conectar

    private fun wifiConnectFlow() {
        setStatus("🔎 Buscando tu PC en la red…")
        wifi.discover { found ->
            val items = found.map { "💻 ${it.second}   (${it.first})" } + "✏️ Escribir la IP manualmente"
            AlertDialog.Builder(this)
                .setTitle(if (found.isEmpty()) "No se encontró la PC automáticamente" else "Elige tu PC")
                .setItems(items.toTypedArray()) { _, which ->
                    if (which < found.size) askPin(found[which].first) else askIpAndPin()
                }
                .show()
            setStatus(if (found.isEmpty()) "No se encontró la PC. Escribe la IP que muestra el servidor." else "Elige tu PC.")
        }
    }

    private fun numberField(hint: String, value: String?, type: Int): EditText =
        EditText(this).apply {
            this.hint = hint
            inputType = type
            setText(value ?: "")
        }

    private fun askPin(ip: String) {
        val et = numberField("PIN de 4 dígitos", prefs.getString("pin", null), InputType.TYPE_CLASS_NUMBER)
        AlertDialog.Builder(this)
            .setTitle("PIN que aparece en la PC")
            .setView(et)
            .setPositiveButton("Conectar") { _, _ -> doPair(ip, et.text.toString()) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun askIpAndPin() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 0)
        }
        val etIp = numberField("IP de la PC (ej. 192.168.1.20)", prefs.getString("ip", null),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val etPin = numberField("PIN", prefs.getString("pin", null), InputType.TYPE_CLASS_NUMBER)
        box.addView(etIp)
        box.addView(etPin)
        AlertDialog.Builder(this)
            .setTitle("Conectar a la PC")
            .setView(box)
            .setPositiveButton("Conectar") { _, _ -> doPair(etIp.text.toString(), etPin.text.toString()) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun doPair(ip: String, pin: String) {
        if (ip.isBlank() || pin.isBlank()) {
            setStatus("Falta la IP o el PIN.")
            return
        }
        setStatus("Conectando con $ip…")
        wifi.pair(ip, pin) { ok, msg ->
            setStatus(msg)
            if (ok) prefs.edit().putString("ip", ip.trim()).putString("pin", pin.trim()).apply()
        }
    }

    private fun btConnectFlow() {
        val c = bt
        if (c == null || !c.isAdapterOn) {
            startBluetooth()
            return
        }
        val devices = c.bondedDevices()
        val identity = if (c.mouseOnly) "Solo mouse" else "Mouse + teclado"
        val items = listOf(
            "📡 Emparejar con una PC nueva (hacer visible)",
            "🖱️ Identificarse como: $identity  (tocar para cambiar)",
            "❓ La PC me reconoce como celular, no como mouse"
        ) + devices.map { "💻 Conectar a ${c.deviceLabel(it)}" }
        AlertDialog.Builder(this)
            .setTitle("Bluetooth")
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    0 -> makeDiscoverable()
                    1 -> switchIdentity(!c.mouseOnly)
                    2 -> showPairingGuide()
                    else -> {
                        val d = devices[which - 3]
                        setStatus("Conectando con ${c.deviceLabel(d)}…")
                        c.connect(d)
                    }
                }
            }
            .show()
    }

    private fun makeDiscoverable() {
        try {
            startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300))
            setStatus("Ahora en la PC: Configuración › Bluetooth › Agregar dispositivo › elige \"${BtHidController.BT_NAME}\".")
        } catch (_: Exception) {
            setStatus("No se pudo hacer visible el celular.")
        }
    }

    private fun switchIdentity(mouseOnly: Boolean) {
        prefs.edit().putBoolean("bt_mouse_only", mouseOnly).apply()
        bt?.close()
        bt = null
        startBluetooth()
        AlertDialog.Builder(this)
            .setTitle(if (mouseOnly) "Ahora: Solo mouse" else "Ahora: Mouse + teclado")
            .setMessage(
                (if (mouseOnly) "La PC lo tratará únicamente como mouse. Los botones de teclado (◀ ▶ F5, escribir) no funcionarán por Bluetooth.\n\n"
                else "La PC lo tratará como mouse y teclado.\n\n") +
                "Como cambió la identidad, en la PC quita el dispositivo y vuelve a emparejarlo (te muestro cómo)."
            )
            .setPositiveButton("Ver cómo") { _, _ -> showPairingGuide() }
            .setNegativeButton("Después", null)
            .show()
    }

    private fun showPairingGuide() {
        AlertDialog.Builder(this)
            .setTitle("Que la PC lo use como mouse")
            .setMessage(
                "Windows guardó tu celular como \"teléfono\" porque lo emparejaste antes de activar el modo mouse. Hazlo de nuevo así:\n\n" +
                "1️⃣ En la PC: Configuración › Bluetooth y dispositivos › tu celular › ⋯ › Quitar dispositivo.\n\n" +
                "2️⃣ En el celular: Ajustes › Bluetooth › la PC › Desvincular / Olvidar.\n\n" +
                "3️⃣ Deja ESTA app abierta en modo 🔵 Bluetooth y toca \"Emparejar con una PC nueva\".\n\n" +
                "4️⃣ En la PC: Agregar dispositivo › Bluetooth › elige \"${BtHidController.BT_NAME}\" y acepta el código.\n\n" +
                "✅ Listo: aparecerá en \"Mouse, teclado y lápiz\" y el puntero se moverá. " +
                "El ícono puede seguir siendo de celular (eso lo decide Android), pero funciona como un mouse real."
            )
            .setPositiveButton("Emparejar ahora") { _, _ -> makeDiscoverable() }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    // ----------------------------------------------------------- controles

    private fun setupTouchpad() {
        findViewById<TouchpadView>(R.id.touchpad).listener = object : TouchpadView.Listener {
            override fun onMove(dx: Float, dy: Float) {
                val c = active ?: return
                if (!c.isConnected) return
                val acc = 1f + min(hypot(dx, dy) / 15f, 2.5f)   // aceleración suave
                val fx = dx * sens * acc + remX
                val fy = dy * sens * acc + remY
                val ix = fx.toInt()
                val iy = fy.toInt()
                remX = fx - ix
                remY = fy - iy
                if (ix != 0 || iy != 0) c.move(ix, iy)
            }

            override fun onScroll(dy: Float) = doScroll(dy)

            override fun onTap(fingers: Int) {
                if (needConnection()) return
                active?.click(
                    when (fingers) { 1 -> Btn.LEFT; 2 -> Btn.RIGHT; else -> Btn.MIDDLE }
                )
            }

            override fun onDragStart() {
                if (needConnection()) return
                active?.buttonDown(Btn.LEFT)
            }

            override fun onDragEnd() {
                active?.buttonUp(Btn.LEFT)
            }
        }
    }

    private fun doScroll(dy: Float) {
        val c = active ?: return
        if (!c.isConnected) return
        scrollAcc += dy
        val step = 28f
        while (scrollAcc >= step) { c.scroll(1); scrollAcc -= step }
        while (scrollAcc <= -step) { c.scroll(-1); scrollAcc += step }
    }

    /** Botón que mantiene presionado el clic mientras el dedo está encima (sirve para arrastrar). */
    private fun holdButton(v: View, b: Int) {
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.isPressed = true
                    if (!needConnection()) active?.buttonDown(b)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    active?.buttonUp(b)
                }
            }
            true
        }
    }

    private fun keyButton(id: Int, key: String) {
        findViewById<Button>(id).setOnClickListener {
            if (!keyboardBlocked() && !needConnection()) active?.key(key)
        }
    }

    private fun setupButtons() {
        holdButton(findViewById(R.id.btnLeft), Btn.LEFT)
        holdButton(findViewById(R.id.btnRight), Btn.RIGHT)

        var lastY = 0f
        findViewById<TextView>(R.id.scrollStrip).setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { lastY = e.y; view.isPressed = true }
                MotionEvent.ACTION_MOVE -> { doScroll(e.y - lastY); lastY = e.y }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.isPressed = false
            }
            true
        }

        keyButton(R.id.btnPrev, "LEFT")
        keyButton(R.id.btnNext, "RIGHT")
        keyButton(R.id.btnF5, "F5")
        keyButton(R.id.btnShiftF5, "SHIFT+F5")
        keyButton(R.id.btnEsc, "ESC")
        keyButton(R.id.btnEnter, "ENTER")
        keyButton(R.id.btnBack, "BACKSPACE")
    }

    private fun setupKeyboard() {
        val send = {
            val t = etText.text.toString()
            if (t.isNotEmpty() && !keyboardBlocked() && !needConnection()) {
                active?.typeText(t)
                etText.setText("")
            }
        }
        findViewById<Button>(R.id.btnSend).setOnClickListener { send() }
        etText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) { send(); true } else false
        }
    }
}
