package com.naldo.gamepad

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

class SettingsActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var statusBox: LinearLayout
    private lateinit var home: EditText
    private val hd = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { refreshStatus(); hd.postDelayed(this, 2000) }
    }

    private fun d(v: Int) = Ui.dp(this, v)
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun copy(t: String) {
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("gamepad", t))
        toast("Copiado")
    }

    private fun share(subject: String, t: String) {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, t)
        }
        startActivity(Intent.createChooser(i, "Compartilhar"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.style(this)
        prefs = getSharedPreferences("gp", MODE_PRIVATE)
        val ctx: Context = this
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(18), d(18), d(18), d(28))
        }
        fun sec(t: String) = root.addView(Ui.section(ctx, t))
        fun card(build: LinearLayout.() -> Unit) {
            val c = Ui.card(ctx)
            c.build()
            Ui.addTo(root, c)
        }
        fun LinearLayout.div() = addView(Ui.divider(ctx))
        fun flag(key: String, def: Boolean) = prefs.getBoolean(key, def)
        fun setFlag(key: String): (Boolean) -> Unit = { v -> prefs.edit().putBoolean(key, v).apply() }
        fun num(key: String, def: Int) = prefs.getInt(key, def)
        fun setNum(key: String): (Int) -> Unit = { v -> prefs.edit().putInt(key, v).apply() }

        root.addView(Ui.topBar(this, "Configurações"))

        val un = prefs.getString("last_unexpected", "") ?: ""
        val cr = prefs.getString("last_crash", "") ?: ""
        if (un.isNotEmpty() || cr.isNotEmpty()) {
            sec("Último aviso")
            card { addView(Ui.label(ctx, listOf(cr, un).filter { it.isNotEmpty() }.joinToString("\n"), 13f, Ui.BAD)) }
        }

        sec("Diagnóstico")
        card {
            addView(Ui.switchRow(ctx, "Gravar log de eventos", "Não registra o que você aperta", flag("log_on", true), setFlag("log_on")))
            div()
            addView(Ui.actionRow(ctx, "Ver log") { showLog() })
            div()
            addView(Ui.actionRow(ctx, "Compartilhar log") { share("Log do Gamelo", Logger.tail(300)) })
            div()
            addView(Ui.actionRow(ctx, "Copiar diagnóstico", "Versões, estado e últimas linhas do log") { copy(Diag.report(ctx)) })
            div()
            addView(Ui.actionRow(ctx, "Limpar log", null, true) { Logger.clear(); toast("Log limpo") })
        }

        sec("Proteção contra encerramento")
        card {
            statusBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            addView(statusBox)
            div()
            addView(Ui.actionRow(ctx, "Isentar da otimização de bateria") {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                } catch (_: Exception) {
                    try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                    catch (_: Exception) { toast("Não consegui abrir essa tela") }
                }
            })
            div()
            addView(Ui.actionRow(ctx, "Info do app") {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            })
            div()
            addView(Ui.actionRow(ctx, "Inicialização automática", "MIUI") {
                try {
                    startActivity(Intent().setComponent(ComponentName("com.miui.securitycenter",
                        "com.miui.permcenter.autostart.AutoStartManagementActivity")))
                } catch (_: Exception) {
                    toast("Procure em Segurança → Permissões → Inicialização automática")
                }
            })
            div()
            addView(Ui.actionRow(ctx, "Abrir Shizuku") {
                val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                if (i != null) startActivity(i) else toast("Shizuku não encontrado")
            })
            div()
            addView(Ui.switchRow(ctx, "Reconectar as teclas sozinho", "Se o processo das teclas cair", flag("auto_reconnect", true), setFlag("auto_reconnect")))
            addView(Ui.label(ctx, "MIUI: trave o app na lista de recentes (cadeado) e escolha \"Sem restrições\" na bateria.", 11f, Ui.DIM)
                .apply { setPadding(d(4), d(4), 0, d(2)) })
        }

        sec("Saída dos botões")
        card {
            addView(Ui.optionList(ctx, listOf<Pair<String, String?>>(
                "Automática" to "Controle virtual no navegador, teclas nos outros apps",
                "Sempre teclas" to "Via Shizuku",
                "Sempre controle virtual" to null,
                "Os dois ao mesmo tempo" to "Teclas e controle virtual juntos"), num("outmode", 0), setNum("outmode")))
            div()
            addView(Ui.confirmRow(ctx, "Restaurar todos os presets", "Vertical e horizontal", hd) {
                val ed = prefs.edit()
                prefs.all.keys.filter { it.startsWith("layout") }.forEach { ed.remove(it) }
                ed.apply()
                Logger.log("presets restaurados pelas configurações do app")
                toast("Restaurado. Reinicie o gamepad.")
            })
            div()
            addView(Ui.actionRow(ctx, "Reiniciar gamepad") { restartGamepad() })
        }

        sec("Botões")
        card {
            addView(Ui.switchRow(ctx, "Nomes nos botões", null, flag("show_labels", true), setFlag("show_labels")))
            addView(Ui.seekRow(ctx, "Vibração", 0, 3, num("vibe", 0),
                { arrayOf("Desligada", "Leve", "Média", "Forte")[it.coerceIn(0, 3)] }, setNum("vibe")))
            addView(Ui.seekRow(ctx, "Opacidade", 30, 100, num("opacity", 100), { "$it%" }, setNum("opacity")))
            addView(Ui.seekRow(ctx, "Área de toque dos botões novos", 0, 24, num("pad_default", 6), { "$it dp" }, setNum("pad_default")))
            addView(Ui.label(ctx, "Vale ao reiniciar o gamepad.", 11f, Ui.DIM)
                .apply { setPadding(d(4), d(6), 0, 0) })
        }
        sec("Analógico e repetição")
        card {
            addView(Ui.seekRow(ctx, "Zona morta (controle virtual)", 0, 40, num("stick_dz", 8), { "$it%" }, setNum("stick_dz")))
            addView(Ui.seekRow(ctx, "Inclinação para virar tecla", 20, 70, num("stick_th", 40), { "$it%" }, setNum("stick_th")))
            addView(Ui.seekRow(ctx, "Repetição: espera para começar", 150, 800, num("rep_delay", 400), { "$it ms" }, setNum("rep_delay")))
            addView(Ui.seekRow(ctx, "Repetição: intervalo", 30, 200, num("rep_int", 70), { "$it ms" }, setNum("rep_int")))
            div()
            addView(Ui.switchRow(ctx, "Repetir também no controle virtual", "Pode atrapalhar andar", flag("rep_pad", false), setFlag("rep_pad")))
        }

        sec("Layouts")
        card {
            addView(Ui.actionRow(ctx, "Exportar layouts", "Copia e compartilha") { exportLayouts() })
            div()
            addView(Ui.actionRow(ctx, "Importar da área de transferência") { importLayouts() })
        }

        sec("Navegador")
        card {
            home = Ui.input(ctx, "Página inicial (vazio = última página)", prefs.getString("browser_home", "") ?: "")
            Ui.addTo(this, home, 6)
            addView(Ui.switchRow(ctx, "Bloquear anúncios e pop-ups", "Vale ao abrir o navegador", flag("adblock", true), setFlag("adblock")))
            div()
            addView(Ui.switchRow(ctx, "Modo computador", "Pede a versão desktop dos sites", flag("desktop_mode", false), setFlag("desktop_mode")))
            div()
            addView(Ui.switchRow(ctx, "Tela cheia na horizontal", null, flag("fs_landscape", false), setFlag("fs_landscape")))
            div()
            addView(Ui.switchRow(ctx, "Tela cheia sobre o entalhe da câmera", null, flag("fs_cutout", true), setFlag("fs_cutout")))
            div()
            addView(Ui.switchRow(ctx, "Fechar a barra de notificações no jogo", "Se você puxar sem querer na tela cheia", flag("fs_block_shade", true), setFlag("fs_block_shade")))
            div()
            addView(Ui.label(ctx, "Nome do controle virtual", 12f, Ui.DIM).apply { setPadding(d(4), d(10), 0, d(2)) })
            addView(Ui.optionList(ctx, listOf<Pair<String, String?>>("Xbox 360" to null, "PlayStation" to null, "Genérico" to null),
                num("pad_id", 0), setNum("pad_id")))
            div()
            addView(Ui.actionRow(ctx, "Limpar cookies e cache", null, true) {
                CookieManager.getInstance().removeAllCookies(null)
                WebStorage.getInstance().deleteAllData()
                try { val w = WebView(ctx); w.clearCache(true); w.destroy() } catch (_: Throwable) {}
                toast("Cookies e cache limpos")
            })
        }

        sec("Sobre")
        card {
            addView(Ui.label(ctx, "Gamelo ${Diag.appVersion(ctx)}", 13f))
            addView(Ui.label(ctx, "WebView ${Diag.webViewVersion()}", 12f, Ui.DIM)
                .apply { setPadding(0, d(2), 0, 0) })
            addView(Ui.label(ctx, "Log: ${Logger.path()}", 10f, Ui.DIM).apply { setPadding(0, d(6), 0, 0) })
        }

        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(root) })
    }

    override fun onResume() { super.onResume(); hd.post(tick) }

    override fun onPause() {
        hd.removeCallbacks(tick)
        prefs.edit().putString("browser_home", home.text.toString().trim()).apply()
        super.onPause()
    }

    private fun refreshStatus() {
        statusBox.removeAllViews()
        fun chipRow(vararg chips: View) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chips.forEach {
                r.addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(d(3), d(3), d(3), d(3)) })
            }
            statusBox.addView(r)
        }
        chipRow(Ui.chip(this, "Bateria", if (Diag.batteryIgnored(this)) 1 else 2),
            Ui.chip(this, "ADB", if (Diag.adbOn(this)) 1 else 2))
        chipRow(Ui.chip(this, "Shizuku", if (Diag.shizukuRunning() && Diag.shizukuPerm()) 1 else 0),
            Ui.chip(this, "Teclas", if (KeyInjector.ready) 1 else 0))
        statusBox.addView(Ui.label(this, "${KeyInjector.status} · gamepad ${if (OverlayService.alive) "ativo" else "parado"}", 11f, Ui.DIM)
            .apply { setPadding(d(4), d(6), 0, d(8)) })
    }

    private fun showLog() {
        val t = Logger.tail(200).ifEmpty { "(log vazio)" }
        val tv = TextView(this).apply {
            text = t; textSize = 11f; typeface = Typeface.MONOSPACE; setPadding(24, 16, 24, 16)
            setTextIsSelectable(true)
        }
        AlertDialog.Builder(this).setTitle("Log (últimas linhas)")
            .setView(ScrollView(this).apply { addView(tv) })
            .setPositiveButton("Fechar", null)
            .setNeutralButton("Copiar") { _, _ -> copy(t) }
            .show()
    }

    private fun restartGamepad() {
        if (!Settings.canDrawOverlays(this)) { toast("Permita a sobreposição na tela inicial do app"); return }
        stopService(Intent(this, OverlayService::class.java))
        hd.postDelayed({ startForegroundService(Intent(this, OverlayService::class.java)) }, 700)
    }

    private fun exportLayouts() {
        val o = JSONObject()
        prefs.all.forEach { (k, v) -> if (k.startsWith("layout2_") && v is String) o.put(k, v) }
        if (o.length() == 0) { toast("Nenhum layout salvo ainda"); return }
        val s = o.toString()
        copy(s)
        share("Layouts do Gamelo", s)
    }

    private fun importLayouts() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val txt = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
        try {
            val o = JSONObject(txt)
            var n = 0
            val ed = prefs.edit()
            o.keys().forEach { k ->
                if (k.startsWith("layout2_")) {
                    val v = o.getString(k)
                    JSONArray(v)
                    ed.putString(k, v); n++
                }
            }
            ed.apply()
            toast(if (n > 0) "$n layouts importados. Reinicie o gamepad." else "Nada para importar")
            if (n > 0) Logger.log("layouts importados: $n")
        } catch (_: Exception) {
            toast("O texto copiado não é um layout válido")
        }
    }
}
