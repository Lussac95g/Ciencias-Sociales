package com.isaac.mouseremoto

/** Botones del mouse como máscara de bits (igual que el reporte HID). */
object Btn {
    const val LEFT = 1
    const val RIGHT = 2
    const val MIDDLE = 4
}

/** Lo que cualquier tipo de conexión (Wi-Fi o Bluetooth) sabe hacer. */
interface RemoteController {
    val isConnected: Boolean
    fun move(dx: Int, dy: Int)
    fun buttonDown(b: Int)
    fun buttonUp(b: Int)
    fun click(b: Int)
    /** n > 0 sube, n < 0 baja (en "muescas" de rueda). */
    fun scroll(n: Int)
    fun typeText(t: String)
    /** Nombres: LEFT, RIGHT, UP, DOWN, ENTER, ESC, BACKSPACE, TAB, SPACE, F1..F12, combinaciones como SHIFT+F5. */
    fun key(name: String)
    fun close()
}
