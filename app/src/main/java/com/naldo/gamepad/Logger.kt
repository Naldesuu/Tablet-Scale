package com.naldo.gamepad

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Log de eventos em arquivo de texto (Android/data/<pacote>/files/gamepad-log.txt). Não grava teclas apertadas. */
object Logger {
    private var file: File? = null
    private var prefs: SharedPreferences? = null
    private val fmt = SimpleDateFormat("dd/MM HH:mm:ss", Locale.US)

    fun init(ctx: Context) {
        if (file != null) return
        val dir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        file = File(dir, "gamepad-log.txt")
        prefs = ctx.getSharedPreferences("gp", Context.MODE_PRIVATE)
    }

    fun path(): String = file?.absolutePath ?: ""

    @Synchronized
    fun log(msg: String) {
        val f = file ?: return
        if (prefs?.getBoolean("log_on", true) == false) return
        try {
            if (f.length() > 500_000) {
                val lines = f.readLines()
                f.writeText(lines.takeLast(lines.size / 2).joinToString("\n") + "\n")
            }
            f.appendText("${fmt.format(Date())}  $msg\n")
        } catch (_: Exception) {}
    }

    @Synchronized
    fun tail(n: Int): String = try {
        val f = file
        if (f != null && f.exists()) f.readLines().takeLast(n).joinToString("\n") else ""
    } catch (_: Exception) { "" }

    @Synchronized
    fun clear() { try { file?.writeText("") } catch (_: Exception) {} }

    fun time(ms: Long): String =
        if (ms <= 0L) "—" else SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(Date(ms))
}
