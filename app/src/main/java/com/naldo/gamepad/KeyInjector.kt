package com.naldo.gamepad

import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import rikka.shizuku.Shizuku
import java.io.OutputStream

/** Abre (via Shizuku) um processo shell que injeta teclas reais no Android. */
object KeyInjector {
    @Volatile var status = "Teclas: desligado"
    @Volatile var ready = false
    private var proc: Process? = null
    private var out: OutputStream? = null
    private var appCtx: Context? = null
    private var attempts = 0
    private val main = Handler(Looper.getMainLooper())

    fun start(ctx: Context) {
        appCtx = ctx.applicationContext
        if (ready) return
        stop()
        try {
            if (!Shizuku.pingBinder()) {
                status = "Teclas: Shizuku não está rodando"; Logger.log("teclas: Shizuku não está rodando"); return
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                status = "Teclas: falta permissão do Shizuku"; Logger.log("teclas: falta permissão do Shizuku"); return
            }
            val m = Shizuku::class.java.getDeclaredMethod(
                "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
            m.isAccessible = true
            val cmd = arrayOf("sh", "-c",
                "CLASSPATH=${ctx.applicationInfo.sourceDir} exec app_process /system/bin com.naldo.gamepad.Injector")
            val p = m.invoke(null, cmd, null, null) as Process
            proc = p
            out = p.outputStream
            status = "Teclas: iniciando…"
            Logger.log("teclas: iniciando processo")
            Thread {
                try {
                    p.inputStream.bufferedReader().forEachLine { l ->
                        if (l.startsWith("READY")) {
                            ready = true; attempts = 0; status = "Teclas: pronto ✔"; Logger.log("teclas: pronto")
                        } else { status = "Teclas: $l"; Logger.log("teclas: $l") }
                    }
                } catch (_: Exception) {}
                val code = try { p.waitFor() } catch (_: Exception) { -1 }
                if (proc === p) {
                    ready = false
                    if (!status.contains("ERR")) status = "Teclas: processo encerrou"
                    Logger.log("teclas: processo encerrou (código $code)")
                    scheduleReconnect()
                }
            }.start()
            Thread {
                try {
                    p.errorStream.bufferedReader().forEachLine { l ->
                        if (!ready) { status = "Teclas erro: $l"; Logger.log("teclas stderr: $l") }
                    }
                } catch (_: Exception) {}
            }.start()
        } catch (t: Throwable) {
            status = "Teclas erro: ${t.javaClass.simpleName} ${t.message}"
            Logger.log("teclas: erro ao iniciar (${t.javaClass.simpleName}: ${t.message})")
        }
    }

    private fun scheduleReconnect() {
        val c = appCtx ?: return
        if (!c.getSharedPreferences("gp", Context.MODE_PRIVATE).getBoolean("auto_reconnect", true)) return
        if (attempts >= 5) { Logger.log("teclas: desisti de reconectar após $attempts tentativas"); return }
        attempts++
        Logger.log("teclas: nova tentativa $attempts em 2 s")
        main.postDelayed({ if (!ready) start(c) }, 2000)
    }

    fun send(code: Int, down: Boolean) {
        if (!ready) return
        try {
            out?.write(("${if (down) "D" else "U"} $code ${Keys.scan(code)}\n").toByteArray())
            out?.flush()
        } catch (e: Exception) {
            ready = false; status = "Teclas: conexão perdida"
            Logger.log("teclas: falha ao enviar (${e.message})")
        }
    }

    /** Repetição de tecla segurada (como num teclado de verdade): n = número da repetição. */
    fun sendRepeat(code: Int, n: Int) {
        if (!ready) return
        try {
            out?.write(("R $code ${Keys.scan(code)} $n\n").toByteArray())
            out?.flush()
        } catch (e: Exception) {
            ready = false; status = "Teclas: conexão perdida"
            Logger.log("teclas: falha ao enviar repetição (${e.message})")
        }
    }

    fun stop() {
        ready = false
        try { out?.close() } catch (_: Exception) {}
        try { proc?.destroy() } catch (_: Exception) {}
        proc = null; out = null
        status = "Teclas: desligado"
    }
}
