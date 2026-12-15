package com.isaac.mouseremoto

/** Descriptor HID (mouse + teclado) y tabla de teclas (distribución US). */
object HidDescriptor {

    const val ID_MOUSE = 1
    const val ID_KEYBOARD = 2

    val DESCRIPTOR: ByteArray = intArrayOf(
        // ---------- Mouse (Report ID 1): botones, X, Y, rueda ----------
        0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x85, 0x01,
        0x09, 0x01, 0xA1, 0x00,
        0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01,
        0x95, 0x03, 0x75, 0x01, 0x81, 0x02,
        0x95, 0x01, 0x75, 0x05, 0x81, 0x03,
        0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38,
        0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
        0xC0, 0xC0,
        // ---------- Teclado (Report ID 2): modificadores + 6 teclas ----------
        0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, 0x02,
        0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01,
        0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
        0x95, 0x01, 0x75, 0x08, 0x81, 0x01,
        0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65,
        0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81, 0x00,
        0xC0
    ).map { it.toByte() }.toByteArray()

    private const val CTRL = 0x01
    private const val SHIFT = 0x02
    private const val ALT = 0x04
    private const val WIN = 0x08

    private val NAMED: Map<String, Int> = mutableMapOf(
        "ENTER" to 0x28, "ESC" to 0x29, "BACKSPACE" to 0x2A, "TAB" to 0x2B, "SPACE" to 0x2C,
        "RIGHT" to 0x4F, "LEFT" to 0x50, "DOWN" to 0x51, "UP" to 0x52,
        "PAGEUP" to 0x4B, "PAGEDOWN" to 0x4E, "HOME" to 0x4A, "END" to 0x4D, "DELETE" to 0x4C
    ).apply { for (i in 1..12) put("F$i", 0x3A + i - 1) }

    private val SYMBOLS: Map<Char, Pair<Int, Int>> = mapOf(
        ' ' to (0 to 0x2C), '\n' to (0 to 0x28), '\t' to (0 to 0x2B),
        '-' to (0 to 0x2D), '=' to (0 to 0x2E), '[' to (0 to 0x2F), ']' to (0 to 0x30),
        '\\' to (0 to 0x31), ';' to (0 to 0x33), '\'' to (0 to 0x34), '`' to (0 to 0x35),
        ',' to (0 to 0x36), '.' to (0 to 0x37), '/' to (0 to 0x38),
        '!' to (SHIFT to 0x1E), '@' to (SHIFT to 0x1F), '#' to (SHIFT to 0x20), '$' to (SHIFT to 0x21),
        '%' to (SHIFT to 0x22), '^' to (SHIFT to 0x23), '&' to (SHIFT to 0x24), '*' to (SHIFT to 0x25),
        '(' to (SHIFT to 0x26), ')' to (SHIFT to 0x27), '_' to (SHIFT to 0x2D), '+' to (SHIFT to 0x2E),
        '{' to (SHIFT to 0x2F), '}' to (SHIFT to 0x30), '|' to (SHIFT to 0x31), ':' to (SHIFT to 0x33),
        '"' to (SHIFT to 0x34), '~' to (SHIFT to 0x35), '<' to (SHIFT to 0x36), '>' to (SHIFT to 0x37),
        '?' to (SHIFT to 0x38)
    )

    /** Devuelve (modificador, código de tecla) o null si no se puede escribir. */
    fun charToKey(ch: Char): Pair<Int, Int>? = when (ch) {
        in 'a'..'z' -> 0 to (0x04 + (ch - 'a'))
        in 'A'..'Z' -> SHIFT to (0x04 + (ch - 'A'))
        in '1'..'9' -> 0 to (0x1E + (ch - '1'))
        '0' -> 0 to 0x27
        else -> SYMBOLS[ch]
    }

    /** "SHIFT+F5", "CTRL+C", "LEFT"… → (modificador, código). */
    fun parseCombo(name: String): Pair<Int, Int>? {
        var mod = 0
        var code = 0
        for (part in name.uppercase().split("+")) {
            when (part) {
                "CTRL" -> mod = mod or CTRL
                "SHIFT" -> mod = mod or SHIFT
                "ALT" -> mod = mod or ALT
                "WIN" -> mod = mod or WIN
                else -> code = NAMED[part]
                    ?: (if (part.length == 1) charToKey(part[0].lowercaseChar())?.second else null)
                    ?: 0
            }
        }
        return if (code == 0 && mod == 0) null else mod to code
    }
}
