package com.naldo.gamepad

import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent

/** Executado com app_process (uid shell). Lê "D <keycode>" / "U <keycode>" do stdin e injeta no sistema. */
object Injector {
    private fun makeInjector(): (InputEvent) -> Unit {
        try {
            val c = Class.forName("android.hardware.input.InputManager")
            val o = c.getMethod("getInstance").invoke(null)
            val m = c.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            return { e -> m.invoke(o, e, 0) }
        } catch (_: Throwable) {}
        val c = Class.forName("android.hardware.input.InputManagerGlobal")
        val o = c.getMethod("getInstance").invoke(null)
        val m = c.getMethod("injectInputEvent", InputEvent::class.java,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        return { e -> m.invoke(o, e, 0, -1) }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            val inject = makeInjector()
            println("READY")
            val rd = java.io.BufferedReader(java.io.InputStreamReader(System.`in`))
            val downs = HashMap<Int, Long>()
            while (true) {
                val line = rd.readLine() ?: break
                val p = line.trim().split(" ")
                if (p.size < 2) continue
                val code = p[1].toIntOrNull() ?: continue
                val scan = if (p.size > 2) (p[2].toIntOrNull() ?: 0) else 0
                val now = SystemClock.uptimeMillis()
                // D = tecla apertada, R = repetição (tecla segurada), U = solta
                val rpt = if (p.size > 3) (p[3].toIntOrNull() ?: 0) else 0
                if (p[0] == "D") downs[code] = now
                val action = if (p[0] == "U") KeyEvent.ACTION_UP else KeyEvent.ACTION_DOWN
                val downTime = downs[code] ?: now
                inject(KeyEvent(downTime, now, action, code, if (p[0] == "R") rpt else 0, 0, -1, scan, 0, InputDevice.SOURCE_KEYBOARD))
            }
        } catch (t: Throwable) {
            println("ERR " + t)
        }
    }
}
