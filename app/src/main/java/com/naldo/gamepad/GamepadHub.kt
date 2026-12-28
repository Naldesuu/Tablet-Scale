package com.naldo.gamepad

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import java.util.Locale

/** Estado do controle virtual (17 botões "standard" + 4 eixos) enviado ao WebView do navegador do app. */
object GamepadHub {
    private val b = FloatArray(17)
    private val a = FloatArray(4)
    @Volatile var browserActive = false
    var web: WebView? = null
    private val main = Handler(Looper.getMainLooper())
    private var pending = false

    fun button(i: Int, v: Float) {
        if (i !in 0..16 || b[i] == v) return
        b[i] = v; flush()
    }

    fun axis(i: Int, v: Float) {
        if (i !in 0..3 || a[i] == v) return
        a[i] = v; flush()
    }

    fun releaseAll() {
        var changed = false
        for (i in b.indices) if (b[i] != 0f) { b[i] = 0f; changed = true }
        for (i in a.indices) if (a[i] != 0f) { a[i] = 0f; changed = true }
        if (changed) flush()
    }

    private fun flush() {
        if (pending) return
        pending = true
        main.postDelayed({ pending = false; push() }, 6)
    }

    private fun f(v: Float) = String.format(Locale.US, "%.3f", v)

    fun push() {
        val w = web ?: return
        val sb = StringBuilder("window.__gp&&window.__gp.s([")
        for (i in b.indices) { if (i > 0) sb.append(','); sb.append(f(b[i])) }
        sb.append("],[")
        for (i in a.indices) { if (i > 0) sb.append(','); sb.append(f(a[i])) }
        sb.append("])")
        w.evaluateJavascript(sb.toString(), null)
    }
}
