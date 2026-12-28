package com.naldo.gamepad

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    private val hd = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences
    private lateinit var warnBox: LinearLayout
    private lateinit var warnText: TextView
    private lateinit var chipsRow: LinearLayout
    private lateinit var keyNote: TextView
    private lateinit var startBtn: Button
    private lateinit var setupBox: LinearLayout
    private var lastSig = ""

    private val tick = object : Runnable {
        override fun run() { refresh(false); hd.postDelayed(this, 1000) }
    }
    private val shizukuListener = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result == PackageManager.PERMISSION_GRANTED) KeyInjector.start(this)
        runOnUiThread { refresh(true) }
    }

    private fun d(v: Int) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.style(this)
        prefs = getSharedPreferences("gp", MODE_PRIVATE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(18), d(22), d(18), d(24))
        }

        // marca
        val brand = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val logo = TextView(this).apply {
            text = "🎮"; textSize = 24f; gravity = Gravity.CENTER
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF5B8CFF.toInt(), 0xFF8E5BFF.toInt()))
                .apply { cornerRadius = d(14).toFloat() }
        }
        brand.addView(logo, LinearLayout.LayoutParams(d(48), d(48)))
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        names.addView(Ui.label(this, "Gamelo", 20f, Ui.TEXT, true))
        names.addView(Ui.label(this, "controle virtual flutuante", 12f, Ui.DIM))
        brand.addView(names, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = d(12) })
        brand.addView(Ui.iconButton(this, "?") { startActivity(Intent(this, HelpActivity::class.java)) })
        Ui.addTo(root, brand, 16)

        // aviso (encerramento inesperado / erro)
        warnText = Ui.label(this, "", 13f, Ui.BAD)
        warnBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            background = Ui.shape(this@MainActivity, 0x22FF5C6C, 14, 0x66FF5C6C, 1)
            setPadding(d(14), d(12), d(14), d(12))
            setOnClickListener {
                prefs.edit().remove("last_unexpected").remove("last_crash").apply()
                visibility = View.GONE
            }
        }
        warnBox.addView(warnText)
        warnBox.addView(Ui.label(this, "Toque para dispensar", 11f, Ui.DIM).apply { setPadding(0, d(4), 0, 0) })
        Ui.addTo(root, warnBox)

        // estado
        val status = Ui.card(this)
        chipsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        status.addView(chipsRow)
        keyNote = Ui.label(this, "", 11f, Ui.DIM).apply { setPadding(d(4), d(8), 0, 0) }
        status.addView(keyNote)
        Ui.addTo(root, status)

        // ação principal
        startBtn = Ui.button(this, "▶  Iniciar gamepad", Ui.PRIMARY) { toggleGamepad() }
        startBtn.textSize = 16f
        root.addView(startBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, d(54)).apply { bottomMargin = d(12) })

        // o que falta configurar
        setupBox = Ui.card(this)
        Ui.addTo(root, setupBox)

        // atalhos
        fun tile(icon: String, title: String, sub: String, onClick: () -> Unit): View {
            val c = Ui.card(this)
            c.addView(Ui.label(this, icon, 26f))
            c.addView(Ui.label(this, title, 15f, Ui.TEXT, true).apply { setPadding(0, d(8), 0, 0) })
            c.addView(Ui.label(this, sub, 12f, Ui.DIM))
            c.background = Ui.ripple(Ui.shape(this, Ui.SURFACE, 16, Ui.STROKE, 1))
            c.setOnClickListener { onClick() }
            return c
        }
        val tiles = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tiles.addView(tile("🌐", "Navegador", "Com controle virtual") {
            startActivity(Intent(this, HomeActivity::class.java))
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = d(6) })
        tiles.addView(tile("⚙", "Configurações", "Log, proteção e ajustes") {
            startActivity(Intent(this, SettingsActivity::class.java))
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = d(6) })
        root.addView(tiles)

        root.addView(Ui.label(this, "v${Diag.appVersion(this)}", 11f, Ui.DIM).apply {
            gravity = Gravity.CENTER; setPadding(0, d(18), 0, 0)
        })

        setContentView(Ads.wrap(this, ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(root) }))

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        Shizuku.addRequestPermissionResultListener(shizukuListener)
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(shizukuListener)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        checkUnexpected()
        refresh(true)
        hd.post(tick)
    }

    override fun onPause() { hd.removeCallbacks(tick); super.onPause() }

    private fun toggleGamepad() {
        if (OverlayService.alive) {
            stopService(Intent(this, OverlayService::class.java))
        } else if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Permita a sobreposição primeiro", Toast.LENGTH_SHORT).show()
        } else {
            startForegroundService(Intent(this, OverlayService::class.java))
        }
        hd.postDelayed({ refresh(true) }, 500)
    }

    private fun ensureShizuku() {
        if (!Shizuku.pingBinder()) {
            Toast.makeText(this, "Abra o Shizuku e inicie o serviço primeiro (veja a Ajuda)", Toast.LENGTH_LONG).show()
            return
        }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            Shizuku.requestPermission(10)
            return
        }
        KeyInjector.start(this)
        refresh(true)
    }

    // se o serviço estava marcado como ativo mas o processo morreu, o sistema o encerrou sem aviso
    private fun checkUnexpected() {
        if (prefs.getBoolean("running", false) && !OverlayService.alive) {
            val msg = "⚠ O gamepad foi encerrado sem aviso. Último sinal: ${Logger.time(prefs.getLong("hb", 0L))}"
            prefs.edit().putBoolean("running", false).putString("last_unexpected", msg).apply()
            Logger.log(msg)
        }
        val crash = prefs.getString("last_crash", "") ?: ""
        val m = listOf(crash, prefs.getString("last_unexpected", "") ?: "").filter { it.isNotEmpty() }.joinToString("\n")
        warnText.text = m
        warnBox.visibility = if (m.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun refresh(force: Boolean) {
        val overlay = Settings.canDrawOverlays(this)
        val keys = KeyInjector.ready
        val alive = OverlayService.alive
        val sig = "$overlay|$keys|$alive|${KeyInjector.status}"
        if (!force && sig == lastSig) return
        lastSig = sig

        chipsRow.removeAllViews()
        fun chip(t: String, on: Boolean) = chipsRow.addView(Ui.chip(this, t, if (on) 1 else 0),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(d(3), 0, d(3), 0) })
        chip("Sobreposição", overlay); chip("Teclas", keys); chip("Gamepad", alive)
        keyNote.text = if (keys) "" else KeyInjector.status
        keyNote.visibility = if (keys) View.GONE else View.VISIBLE

        startBtn.text = if (alive) "■  Parar gamepad" else "▶  Iniciar gamepad"
        startBtn.setTextColor(if (alive) Ui.BAD else Color.WHITE)
        startBtn.background = Ui.ripple(Ui.shape(this, if (alive) 0x33FF5C6C else Ui.ACCENT, 14))

        setupBox.removeAllViews()
        if (!overlay || !keys) {
            setupBox.addView(Ui.label(this, "FALTA CONFIGURAR", 11f, Ui.WARN, true).apply { setPadding(d(4), 0, 0, d(2)) })
            if (!overlay) {
                setupBox.addView(Ui.actionRow(this, "Permitir sobreposição na tela", "Necessário para os botões flutuantes") {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                })
            }
            if (!overlay && !keys) setupBox.addView(Ui.divider(this))
            if (!keys) {
                setupBox.addView(Ui.actionRow(this, "Ativar teclas reais (Shizuku)", "Opcional · para controlar outros apps") {
                    ensureShizuku()
                })
            }
            setupBox.visibility = View.VISIBLE
        } else {
            setupBox.visibility = View.GONE
        }
    }
}
