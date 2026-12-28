package com.naldo.gamepad

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import rikka.shizuku.Shizuku
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class BtnView(ctx: Context, val b: Btn) : View(ctx) {
    var down = false
    var sel = false
    var edit = false
    var ox = 0f
    var oy = 0f
    var moved = false
    var viaPad = false
    var viaKey = false
    var showLabel = true
    val st = BooleanArray(4)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun shape(c: Canvas, r: RectF) {
        when (b.shape) {
            0, 4 -> c.drawOval(r, p)
            3 -> c.drawRoundRect(r, r.height() * 0.2f, r.height() * 0.2f, p)
            else -> c.drawRoundRect(r, r.height() / 2.2f, r.height() / 2.2f, p)
        }
    }

    override fun onDraw(c: Canvas) {
        val pd = b.pad.toFloat()
        if (edit) { // área de toque
            if (sel) {
                p.style = Paint.Style.FILL; p.color = 0x335B8CFF
                c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = 0xFF5B8CFF.toInt()
                c.drawRect(2f, 2f, width - 2f, height - 2f, p)
            } else if (pd > 0f) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = 0x885B8CFF.toInt()
                p.pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
                c.drawRect(1f, 1f, width - 1f, height - 1f, p)
                p.pathEffect = null
            }
        }
        val w = width - 2f * pd
        val h = height - 2f * pd
        val r = RectF(pd + 4f, pd + 4f, pd + w - 4f, pd + h - 4f)
        if (b.shape == 4) {
            p.style = Paint.Style.FILL; p.color = 0x99171A21.toInt()
            c.drawOval(r, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = if (sel) 7f else 3f
            p.color = if (sel) 0xFFFFB454.toInt() else 0xAA5B8CFF.toInt()
            c.drawOval(r, p)
            val rad = min(w, h) / 2f
            val tr = rad * 0.42f
            val cx = pd + w / 2f + ox * (rad - tr - 4f)
            val cy = pd + h / 2f + oy * (rad - tr - 4f)
            p.style = Paint.Style.FILL
            p.color = if (down) 0xFF5B8CFF.toInt() else 0xDD3A4152.toInt()
            c.drawCircle(cx, cy, tr, p)
            p.color = Color.WHITE
            p.textAlign = Paint.Align.CENTER
            p.textSize = tr * 0.8f
            if (showLabel) c.drawText(b.l, cx, cy - (p.descent() + p.ascent()) / 2f, p)
            return
        }
        p.style = Paint.Style.FILL
        p.color = if (down) 0xF05B8CFF.toInt() else 0xB3171A21.toInt()
        shape(c, r)
        p.style = Paint.Style.STROKE
        p.strokeWidth = if (sel) 7f else 3f
        p.color = if (sel) 0xFFFFB454.toInt() else 0xAA5B8CFF.toInt()
        shape(c, r)
        p.style = Paint.Style.FILL
        p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.textSize = min(w, h) * 0.45f
        while (p.measureText(b.l) > w * 0.85f && p.textSize > 6f) p.textSize -= 1f
        if (showLabel) c.drawText(b.l, pd + w / 2f, pd + h / 2f - (p.descent() + p.ascent()) / 2f, p)
    }
}

/** Camada de edição em tela cheia: desenha o retângulo de seleção. */
class EditLayer(ctx: Context) : View(ctx) {
    var rect: RectF? = null
    private val fill = Paint().apply { color = 0x335B8CFF }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 3f; color = 0xFF5B8CFF.toInt()
    }
    override fun onDraw(c: Canvas) {
        rect?.let { c.drawRect(it, fill); c.drawRect(it, line) }
    }
}

class OverlayService : Service() {
    companion object {
        @Volatile var alive = false
        @Volatile var instance: OverlayService? = null
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: SharedPreferences
    private val hd = Handler(Looper.getMainLooper())
    private var dens = 1f

    private var layout = mutableListOf<Btn>()
    private val views = mutableMapOf<String, BtnView>()
    private val lps = mutableMapOf<String, WindowManager.LayoutParams>()
    private val sel = mutableSetOf<String>()
    private val held = mutableSetOf<Int>()
    private val repeaters = mutableMapOf<String, Runnable>()

    private var bar: View? = null
    private var barLp: WindowManager.LayoutParams? = null
    private var eyeBtn: TextView? = null
    private var mini: View? = null
    private var panel: View? = null
    private var panelLp: WindowManager.LayoutParams? = null
    private var menu: View? = null
    private var picker: View? = null
    private var settings: View? = null
    private var layer: EditLayer? = null
    private var selLabel: TextView? = null
    private var resetBtn: Button? = null
    private var confirmReset = false
    private var pickSlot = -1

    private var presetId = "ps"
    private var lastOri = "l"
    private var curOri = "l"
    private var edit = false
    private var buttonsHidden = false

    // gestos da camada de edição
    private var gMode = 0 // 1 = mover grupo, 2 = retângulo de seleção
    private var gX = 0f
    private var gY = 0f
    private var gMoved = false
    private var gHit: String? = null
    private var dragStart = mapOf<String, Pair<Int, Int>>()

    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, s: Int) = START_STICKY

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences("gp", MODE_PRIVATE)
        dens = resources.displayMetrics.density
        lastOri = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) "l" else "p"
        startFg()
        alive = true
        instance = this
        if (prefs.getBoolean("running", false)) {
            val msg = "⚠ gamepad reiniciado após encerramento inesperado (último sinal ${Logger.time(prefs.getLong("hb", 0L))})"
            Logger.log(msg)
            prefs.edit().putString("last_unexpected", msg).apply()
        }
        prefs.edit().putBoolean("running", true).apply()
        Logger.log("serviço do gamepad iniciado (Android ${Build.VERSION.RELEASE}) · ADB ${if (Diag.adbOn(this)) "ligado" else "desligado"} · bateria isenta: ${Diag.batteryIgnored(this)}")
        hd.post(heartbeat)
        try {
            Shizuku.addBinderDeadListener(shizukuDead)
            Shizuku.addBinderReceivedListener(shizukuUp)
        } catch (_: Throwable) {}
        try {
            contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ADB_ENABLED), false, adbObs)
        } catch (_: Exception) {}
        KeyInjector.start(this)
        presetId = prefs.getString("preset", "ps") ?: "ps"
        buildBar()
        loadPreset(presetId, false)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val o = if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) "l" else "p"
        if (o == lastOri) return
        lastOri = o
        Logger.log("orientação: ${if (o == "l") "horizontal" else "vertical"}")
        loadPreset(presetId, false) // carrega o layout salvo para esta orientação
        barLp?.let { lp ->
            lp.x = lp.x.coerceIn(0, max(0, scrW() - dp(120))); lp.y = lp.y.coerceIn(0, max(0, scrH() - dp(60)))
            bar?.let { b -> try { wm.updateViewLayout(b, lp) } catch (_: Exception) {} }
        }
        if (mini != null) showMini()
        if (edit) showPanel()
    }

    private val heartbeat = object : Runnable {
        var n = 0
        override fun run() {
            prefs.edit().putLong("hb", System.currentTimeMillis()).apply()
            if (++n % 12 == 0) Logger.log("ativo")
            hd.postDelayed(this, 5000)
        }
    }
    private val shizukuDead = Shizuku.OnBinderDeadListener { Logger.log("Shizuku: o serviço encerrou (binder morreu)") }
    private val shizukuUp = Shizuku.OnBinderReceivedListener {
        Logger.log("Shizuku: serviço ativo")
        if (!KeyInjector.ready) KeyInjector.start(this@OverlayService)
    }
    private val adbObs = object : ContentObserver(hd) {
        override fun onChange(selfChange: Boolean) {
            Logger.log("ADB (depuração USB): " + if (Diag.adbOn(this@OverlayService)) "ligado" else "DESLIGADO")
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        Logger.log("sistema pediu memória (onTrimMemory, nível $level)")
    }

    override fun onLowMemory() {
        super.onLowMemory()
        Logger.log("pouca memória no sistema (onLowMemory)")
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        Logger.log("app removido da lista de recentes")
    }

    override fun onDestroy() {
        hd.removeCallbacks(heartbeat)
        try { Shizuku.removeBinderDeadListener(shizukuDead); Shizuku.removeBinderReceivedListener(shizukuUp) } catch (_: Throwable) {}
        try { contentResolver.unregisterContentObserver(adbObs) } catch (_: Exception) {}
        prefs.edit().putBoolean("running", false).apply()
        Logger.log("serviço do gamepad encerrado normalmente")
        alive = false
        instance = null
        releaseAll()
        clearButtons()
        listOf(bar, mini, panel, menu, picker, layer, settings).forEach { v -> v?.let { rm(it) } }
        KeyInjector.stop()
        super.onDestroy()
    }

    // ---------- util ----------
    private fun dp(v: Int) = (v * dens).toInt()
    private fun rm(v: View) { try { wm.removeView(v) } catch (_: Exception) {} }
    private fun bg(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius * dens }
    private fun panelBg(r: Int = 18) = Ui.shape(this, 0xF2171A21.toInt(), r, Ui.STROKE, 1)
    private fun sheetTitle(t: String, onClose: () -> Unit): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(6), dp(2), dp(2), dp(6))
        addView(Ui.label(this@OverlayService, t, 16f, Ui.TEXT, true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(Ui.iconButton(this@OverlayService, "✕") { onClose() })
    }

    private fun scrW(): Int {
        val dm = resources.displayMetrics
        return if (lastOri == "l") max(dm.widthPixels, dm.heightPixels) else min(dm.widthPixels, dm.heightPixels)
    }
    private fun scrH(): Int {
        val dm = resources.displayMetrics
        return if (lastOri == "l") min(dm.widthPixels, dm.heightPixels) else max(dm.widthPixels, dm.heightPixels)
    }

    private fun wlp(w: Int, h: Int, x: Int, y: Int, extra: Int = 0) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or extra,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START; this.x = x; this.y = y }

    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("gp", "Gamepad", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "gp").setContentTitle("Gamelo ativo")
            .setSmallIcon(android.R.drawable.ic_media_play).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
    }

    private fun setKey(code: Int, down: Boolean) {
        if (code == 0) return
        if (down) { if (held.add(code)) KeyInjector.send(code, true) }
        else if (held.remove(code)) KeyInjector.send(code, false)
    }

    private fun releaseAll() {
        repeaters.values.forEach { hd.removeCallbacks(it) }
        repeaters.clear()
        held.forEach { KeyInjector.send(it, false) }
        held.clear()
        GamepadHub.releaseAll()
    }

    // ---------- layout / presets (salvo separado por orientação) ----------
    private fun layoutKey() = "layout2_${presetId}_$curOri"

    /** Chamado pela tela de favoritos: troca o preset do gamepad em execução. */
    fun switchPreset(id: String) {
        if (id == presetId || Presets.all.none { it.id == id }) return
        prefs.edit().putString("preset", id).apply()
        loadPreset(id, false)
        Logger.log("preset trocado por um favorito: $id")
    }

    private fun loadPreset(id: String, reset: Boolean) {
        presetId = id
        curOri = lastOri
        clearButtons()
        sel.clear()
        val legacy = if (curOri == "l" && id !in setOf("ps", "xbox", "switch")) prefs.getString("layout_$id", null) else null
        val saved = if (reset) null else (prefs.getString(layoutKey(), null) ?: legacy)
        layout = if (saved != null) parse(saved) else Presets.build(id, scrW(), scrH(), dens, prefs.getInt("pad_default", 6))
        layout.forEach { addBtn(it) }
        raiseBar() // a barra sempre fica acima dos botões
        if (edit) { views.values.forEach { it.edit = true; it.invalidate() }; raiseEditUi() }
        layout.forEach { applyVis(it) }
        refreshSel()
    }

    private fun parse(s: String): MutableList<Btn> {
        val a = JSONArray(s)
        val out = mutableListOf<Btn>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            out.add(Btn(o.getString("id"), o.getString("l"), o.getInt("x"), o.getInt("y"), o.getInt("s"),
                o.getInt("shape"), o.getDouble("tx").toFloat(), o.getDouble("ty").toFloat(),
                if (o.has("k")) o.getInt("k") else Presets.defaultKey(presetId, o.getString("id")),
                o.optDouble("wu", 1.0).toFloat(), o.optInt("pd", dp(prefs.getInt("pad_default", 6))),
                o.optInt("ku", 0), o.optInt("kd", 0), o.optInt("kl", 0), o.optInt("kr", 0),
                o.optBoolean("hd", false),
                o.optInt("gp", Presets.defaultGp(presetId, o.getString("id"))),
                o.optInt("ga", Presets.defaultAxis(presetId, o.getString("id"))),
                o.optBoolean("rp", Presets.defaultRep(presetId, o.getString("id")))))
        }
        return out
    }

    private fun save() {
        val a = JSONArray()
        layout.forEach {
            a.put(JSONObject().put("id", it.id).put("l", it.l).put("x", it.x).put("y", it.y)
                .put("s", it.s).put("shape", it.shape).put("tx", it.tx.toDouble()).put("ty", it.ty.toDouble())
                .put("k", it.key).put("wu", it.wu.toDouble()).put("pd", it.pad)
                .put("ku", it.kU).put("kd", it.kD).put("kl", it.kL).put("kr", it.kR).put("hd", it.hidden)
                .put("gp", it.gp).put("ga", it.gpAxis).put("rp", it.rep))
        }
        prefs.edit().putString(layoutKey(), a.toString()).apply()
    }

    private fun clearButtons() {
        releaseAll()
        views.values.forEach { rm(it) }
        views.clear(); lps.clear()
    }

    private fun addBtn(b: Btn) {
        val v = BtnView(this, b)
        val lp = wlp(b.w + 2 * b.pad, b.hh + 2 * b.pad, b.x - b.pad, b.y - b.pad)
        v.setOnTouchListener { _, e -> if (b.shape == 4) onStick(b, v, e) else onBtn(b, v, e) }
        v.showLabel = prefs.getBoolean("show_labels", true)
        try { wm.addView(v, lp) } catch (e: Exception) {
            Logger.log("falha ao criar a janela do botão ${b.l}: ${e.message}"); return
        }
        views[b.id] = v; lps[b.id] = lp
        applyVis(b)
    }

    private fun applyVis(b: Btn) {
        val v = views[b.id] ?: return
        val op0 = prefs.getInt("opacity", 100) / 100f
        val op = if (edit) max(op0, 0.4f) else op0
        v.alpha = if (b.hidden) min(0.35f, op) else op
        v.visibility = if (buttonsHidden || (b.hidden && !edit)) View.GONE else View.VISIBLE
    }

    private fun applyGeom(b: Btn) {
        val lp = lps[b.id] ?: return
        val v = views[b.id] ?: return
        lp.width = b.w + 2 * b.pad; lp.height = b.hh + 2 * b.pad
        lp.x = b.x - b.pad; lp.y = b.y - b.pad
        wm.updateViewLayout(v, lp); v.invalidate()
    }

    // ---------- toque nos botões (modo jogo) ----------
    private fun onBtn(b: Btn, v: BtnView, e: MotionEvent): Boolean {
        if (edit) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.down = true; v.invalidate()
                v.viaPad = padOn() && b.gp >= 0
                v.viaKey = if (outMode() == 3) b.key != 0 else !v.viaPad
                buzz()
                if (v.viaPad) GamepadHub.button(b.gp, 1f)
                if (v.viaKey) setKey(b.key, true)
                if (b.rep) startRepeat(b, v)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.down = false; v.invalidate()
                stopRepeat(b.id)
                if (v.viaPad) GamepadHub.button(b.gp, 0f)
                if (v.viaKey) setKey(b.key, false)
                v.viaPad = false; v.viaKey = false
            }
        }
        return true
    }

    // saída: controle virtual (navegador do app) ou teclas reais (Shizuku)
    // repetição ao segurar: teclas = eventos de repetição reais; controle virtual = soltar e apertar de novo
    private fun startRepeat(b: Btn, v: BtnView) {
        stopRepeat(b.id)
        val usePad = v.viaPad && !v.viaKey
        if (usePad && !prefs.getBoolean("rep_pad", false)) return
        if (!usePad && b.key == 0) return
        val delay = prefs.getInt("rep_delay", 400).toLong()
        val every = prefs.getInt("rep_int", 70).toLong()
        val r = object : Runnable {
            var n = 0
            override fun run() {
                if (!v.down) return
                n++
                if (usePad) {
                    val g = b.gp
                    GamepadHub.button(g, 0f)
                    hd.postDelayed({ if (v.down) GamepadHub.button(g, 1f) }, 25)
                } else {
                    KeyInjector.sendRepeat(b.key, n)
                }
                hd.postDelayed(this, every)
            }
        }
        repeaters[b.id] = r
        hd.postDelayed(r, delay)
    }

    private fun stopRepeat(id: String) {
        repeaters.remove(id)?.let { hd.removeCallbacks(it) }
    }

    private fun buzz() {
        val lvl = prefs.getInt("vibe", 0)
        if (lvl <= 0) return
        val ms = longArrayOf(0L, 10L, 22L, 40L)[lvl.coerceIn(0, 3)]
        try {
            getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {}
    }

    private fun outMode() = prefs.getInt("outmode", 0) // 0 = automático, 1 = sempre teclas, 2 = sempre controle virtual, 3 = os dois ao mesmo tempo
    private fun padOn() = when (outMode()) { 0 -> GamepadHub.browserActive; 1 -> false; else -> true }

    private fun onStick(b: Btn, v: BtnView, e: MotionEvent): Boolean {
        if (edit) return true
        val codes = intArrayOf(b.kU, b.kD, b.kL, b.kR)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) { v.down = true; v.moved = false; v.viaPad = padOn() && b.gpAxis >= 0; v.viaKey = if (outMode() == 3) true else !v.viaPad }
                val rad = min(b.w, b.hh) / 2f
                var nx = (e.x - v.width / 2f) / rad
                var ny = (e.y - v.height / 2f) / rad
                val len = hypot(nx, ny)
                if (len > 1f) { nx /= len; ny /= len }
                v.ox = nx; v.oy = ny
                val th = prefs.getInt("stick_th", 40) / 100f
                if (len > th) v.moved = true
                if (v.viaPad) {
                    // proporcional (-1..1) com zona morta configurável, reescalonada a partir da borda dela
                    val dzv = prefs.getInt("stick_dz", 8) / 100f
                    val cl = min(len, 1f)
                    val m = if (cl < dzv) 0f else (cl - dzv) / (1f - dzv)
                    val k = if (cl > 0f) m / cl else 0f
                    GamepadHub.axis(b.gpAxis, nx * k)
                    GamepadHub.axis(b.gpAxis + 1, ny * k)
                }
                if (v.viaKey) {
                    val want = booleanArrayOf(ny < -th, ny > th, nx < -th, nx > th)
                    for (i in 0..3) if (v.st[i] != want[i]) { v.st[i] = want[i]; setKey(codes[i], want[i]) }
                }
                v.invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.down = false; v.ox = 0f; v.oy = 0f
                if (v.viaPad) { GamepadHub.axis(b.gpAxis, 0f); GamepadHub.axis(b.gpAxis + 1, 0f); v.viaPad = false }
                v.viaKey = false
                for (i in 0..3) if (v.st[i]) { v.st[i] = false; setKey(codes[i], false) }
                if (e.actionMasked == MotionEvent.ACTION_UP && !v.moved) {
                    val padDone = padOn() && b.gp >= 0
                    if (padDone) {
                        val g = b.gp
                        GamepadHub.button(g, 1f)
                        hd.postDelayed({ GamepadHub.button(g, 0f) }, 80)
                    }
                    if ((!padDone || outMode() == 3) && b.key != 0) {
                        val k = b.key
                        KeyInjector.send(k, true)
                        hd.postDelayed({ KeyInjector.send(k, false) }, 80)
                    }
                }
                v.invalidate()
            }
        }
        return true
    }

    // ---------- barra ----------
    private fun buildBar() {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = Ui.shape(this@OverlayService, 0xE6171A21.toInt(), 24, Ui.STROKE, 1); setPadding(dp(4), dp(2), dp(4), dp(2)) }
        val lp = wlp(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, dp(8), dp(8))
        fun tv(t: String, color: Int = Ui.TEXT, f: (() -> Unit)?) = TextView(this).apply {
            text = t; textSize = 19f; setTextColor(color); gravity = Gravity.CENTER
            setPadding(dp(11), dp(8), dp(11), dp(8))
            if (f != null) setOnClickListener { f() }
        }
        val handle = tv("⠿", Ui.DIM, null)
        var dx = 0f
        var dy = 0f
        handle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = lp.x - e.rawX; dy = lp.y - e.rawY }
                MotionEvent.ACTION_MOVE -> { lp.x = (e.rawX + dx).toInt(); lp.y = (e.rawY + dy).toInt(); wm.updateViewLayout(row, lp) }
            }
            true
        }
        row.addView(handle)
        row.addView(tv("✎", Ui.ACCENT) { setEdit(!edit) })
        row.addView(tv("▦", Ui.OK) { toggleMenu() })
        val eye = tv("👁", Ui.TEXT) { setButtonsHidden(!buttonsHidden) }
        eyeBtn = eye
        row.addView(eye)
        row.addView(tv("⚙", Ui.WARN) { toggleSettings() })
        row.addView(tv("—", Ui.DIM) { setBarMin(true) })
        row.addView(tv("✕", Ui.BAD) { stopSelf() })
        wm.addView(row, lp)
        bar = row; barLp = lp
    }

    // esconder/mostrar todos os botões do gamepad
    private fun setButtonsHidden(h: Boolean) {
        if (h) { setEdit(false); releaseAll() }
        buttonsHidden = h
        layout.forEach { applyVis(it) }
        eyeBtn?.text = if (h) "🚫" else "👁"
    }

    // minimizar só a barra (os botões continuam como estão)
    private fun setBarMin(m: Boolean) {
        if (m) {
            setEdit(false); hideMenu(); hidePicker(); hideSettings()
            bar?.visibility = View.GONE
            showMini()
        } else {
            hideMini()
            bar?.visibility = View.VISIBLE
        }
    }

    private fun showMini() {
        hideMini()
        val t = TextView(this).apply {
            text = "🎮"; textSize = 24f; gravity = Gravity.CENTER; background = Ui.shape(this@OverlayService, 0xE65B8CFF.toInt(), 26, 0x55FFFFFF, 1)
        }
        val lp = wlp(dp(52), dp(52),
            prefs.getInt("mx", dp(16)).coerceIn(0, max(0, scrW() - dp(52))),
            prefs.getInt("my", dp(200)).coerceIn(0, max(0, scrH() - dp(52))))
        var dx = 0f
        var dy = 0f
        var sx = 0f
        var sy = 0f
        var moved = false
        t.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = lp.x - e.rawX; dy = lp.y - e.rawY; sx = e.rawX; sy = e.rawY; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - sx) > dp(8) || abs(e.rawY - sy) > dp(8)) moved = true
                    if (moved) { lp.x = (e.rawX + dx).toInt(); lp.y = (e.rawY + dy).toInt(); wm.updateViewLayout(t, lp) }
                }
                MotionEvent.ACTION_UP -> {
                    prefs.edit().putInt("mx", lp.x).putInt("my", lp.y).apply()
                    if (!moved) setBarMin(false)
                }
            }
            true
        }
        wm.addView(t, lp)
        mini = t
    }

    private fun hideMini() { mini?.let { rm(it) }; mini = null }

    // ---------- menu de presets ----------
    private fun toggleMenu() {
        if (menu != null) { hideMenu(); return }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }
        col.addView(sheetTitle("Controle") { hideMenu() })
        Presets.all.forEach { p ->
            col.addView(Ui.pickRow(this, p.name, p.id == presetId) {
                prefs.edit().putString("preset", p.id).apply()
                loadPreset(p.id, false); hideMenu()
            })
        }
        val sv = ScrollView(this).apply { background = panelBg(); addView(col) }
        val lp = wlp(dp(290), min(dp(380), scrH() - dp(40)), 0, 0)
        lp.gravity = Gravity.CENTER
        wm.addView(sv, lp)
        menu = sv
    }

    private fun raiseBar() {
        val b = bar ?: return
        val lp = barLp ?: return
        rm(b); wm.addView(b, lp)
    }

    // ---------- configurações ----------
    private fun toggleSettings() { if (settings != null) hideSettings() else showSettings() }

    private fun hideSettings() { settings?.let { rm(it) }; settings = null }

    private fun showSettings() {
        hideSettings(); hideMenu()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(12))
        }
        fun head(t: String) = Ui.section(this, t)
        col.addView(sheetTitle("Ajustes") { hideSettings() })
        col.addView(head("Saída"))
        col.addView(Ui.optionList(this, listOf<Pair<String, String?>>(
            "Automática" to "Virtual no navegador, teclas fora",
            "Sempre teclas" to null,
            "Sempre controle virtual" to null,
            "Os dois ao mesmo tempo" to "Teclas e controle virtual juntos"), outMode()) { i ->
            prefs.edit().putInt("outmode", i).apply(); releaseAll()
        })
        col.addView(head("Restaurar preset"))
        col.addView(Ui.confirmRow(this, "Esta orientação", null, hd) { restoreCurrent(); hideSettings() })
        col.addView(Ui.confirmRow(this, "Vertical e horizontal", null, hd) { restoreBoth(); hideSettings() })
        col.addView(Ui.confirmRow(this, "Todos os presets", null, hd) { restoreAll(); hideSettings() })
        col.addView(head("Barra e teclas"))
        col.addView(Ui.actionRow(this, "Trazer a barra para o canto") { resetBar() })
        val st = Ui.label(this, KeyInjector.status, 12f, Ui.DIM).apply { setPadding(dp(4), dp(6), dp(4), dp(2)) }
        col.addView(st)
        col.addView(Ui.actionRow(this, "Reconectar teclas") {
            KeyInjector.stop(); KeyInjector.start(this)
            hd.postDelayed({ st.text = KeyInjector.status }, 1500)
        })
        val sv = ScrollView(this).apply { background = panelBg(); addView(col) }
        val lp = wlp(dp(330), min(dp(420), scrH() - dp(40)), 0, 0)
        lp.gravity = Gravity.CENTER
        wm.addView(sv, lp)
        settings = sv
    }

    private fun restoreCurrent() { loadPreset(presetId, true); save() }

    private fun restoreBoth() {
        prefs.edit().remove("layout2_${presetId}_l").remove("layout2_${presetId}_p").remove("layout_$presetId").apply()
        loadPreset(presetId, true); save()
    }

    private fun restoreAll() {
        val ed = prefs.edit()
        prefs.all.keys.filter { it.startsWith("layout") }.forEach { ed.remove(it) }
        ed.apply()
        loadPreset(presetId, true); save()
    }

    private fun resetBar() {
        barLp?.let { lp ->
            lp.x = dp(8); lp.y = dp(8)
            bar?.let { try { wm.updateViewLayout(it, lp) } catch (_: Exception) {} }
        }
        prefs.edit().putInt("mx", dp(16)).putInt("my", dp(200)).apply()
        if (mini != null) showMini()
    }

    private fun hideMenu() { menu?.let { rm(it) }; menu = null }

    // ---------- modo editar ----------
    private fun selBs() = layout.filter { it.id in sel }

    private fun setEdit(on: Boolean) {
        if (on == edit) return
        edit = on
        sel.clear()
        if (on) {
            if (buttonsHidden) setButtonsHidden(false)
            views.values.forEach { it.edit = true; it.invalidate() }
            layout.forEach { applyVis(it) }
            raiseEditUi()
            showPanel()
        } else {
            views.values.forEach { it.edit = false; it.invalidate() }
            layout.forEach { applyVis(it) }
            hidePanel(); hidePicker()
            layer?.let { rm(it) }; layer = null
            save()
        }
        refreshSel()
    }

    /** Põe a camada de seleção acima dos botões e a barra/painel acima da camada. */
    private fun raiseEditUi() {
        layer?.let { rm(it) }
        val l = EditLayer(this).apply { setBackgroundColor(0x28FFFFFF) } // levemente clara: indica modo edição
        l.setOnTouchListener { _, e -> onLayer(e, l) }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        wm.addView(l, lp)
        layer = l
        bar?.let { b -> barLp?.let { rm(b); wm.addView(b, it) } }
        panel?.let { p -> panelLp?.let { rm(p); wm.addView(p, it) } }
    }

    private fun hitBtn(x: Float, y: Float): Btn? = layout.lastOrNull {
        x >= it.x - dp(3) && x <= it.x + it.w + dp(3) && y >= it.y - dp(3) && y <= it.y + it.hh + dp(3)
    }

    private fun onLayer(e: MotionEvent, l: EditLayer): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gX = e.rawX; gY = e.rawY; gMoved = false
                val hit = hitBtn(e.rawX, e.rawY)
                if (hit != null) {
                    gHit = hit.id
                    if (hit.id !in sel) { sel.clear(); sel.add(hit.id) }
                    dragStart = selBs().associate { it.id to (it.x to it.y) }
                    gMode = 1
                    refreshSel()
                } else {
                    gHit = null
                    gMode = 2
                    l.rect = RectF(gX, gY, gX, gY); l.invalidate()
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(e.rawX - gX) > dp(6) || abs(e.rawY - gY) > dp(6)) gMoved = true
                if (gMode == 1 && gMoved) moveGroup(e.rawX - gX, e.rawY - gY)
                if (gMode == 2) {
                    l.rect = RectF(min(gX, e.rawX), min(gY, e.rawY), max(gX, e.rawX), max(gY, e.rawY))
                    l.invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (gMode == 1) {
                    if (!gMoved && sel.size > 1) { val h = gHit; sel.clear(); if (h != null) sel.add(h) }
                    save()
                } else if (gMode == 2) {
                    val r = l.rect
                    l.rect = null; l.invalidate()
                    sel.clear()
                    if (gMoved && r != null) {
                        layout.forEach {
                            val br = RectF(it.x.toFloat(), it.y.toFloat(), (it.x + it.w).toFloat(), (it.y + it.hh).toFloat())
                            if (RectF.intersects(r, br)) sel.add(it.id)
                        }
                    }
                }
                gMode = 0
                refreshSel()
            }
        }
        return true
    }

    private fun moveGroup(dx: Float, dy: Float) {
        val bs = selBs()
        if (bs.isEmpty()) return
        val minX = bs.minOf { dragStart[it.id]!!.first }
        val maxR = bs.maxOf { dragStart[it.id]!!.first + it.w }
        val minY = bs.minOf { dragStart[it.id]!!.second }
        val maxB = bs.maxOf { dragStart[it.id]!!.second + it.hh }
        val loX = -minX
        val loY = -minY
        val cdx = dx.toInt().coerceIn(loX, max(loX, scrW() - maxR))
        val cdy = dy.toInt().coerceIn(loY, max(loY, scrH() - maxB))
        bs.forEach {
            val st = dragStart[it.id]!!
            it.x = st.first + cdx; it.y = st.second + cdy
            applyGeom(it)
        }
    }

    private fun refreshSel() {
        views.forEach { (id, v) -> v.sel = edit && id in sel; v.invalidate() }
        val l = selBs()
        selLabel?.text = when {
            l.isEmpty() -> "Arraste para selecionar"
            l.size == 1 -> {
                val b = l[0]
                val keyTxt = if (b.shape == 4) "↑${Keys.name(b.kU)} ↓${Keys.name(b.kD)} ←${Keys.name(b.kL)} →${Keys.name(b.kR)} ●${Keys.name(b.key)}"
                else Keys.name(b.key)
                "${b.l}  ·  $keyTxt  ·  ${padTxt(b)}" +
                    (if (b.hidden) "  🚫" else "") + (if (b.rep) "  ⟳" else "")
            }
            else -> "${l.size} selecionados"
        }
    }

    private fun showPanel() {
        hidePanel()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = panelBg()
            setPadding(dp(8), dp(6), dp(8), dp(8))
        }
        val lp = wlp(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            prefs.getInt("px", dp(16)).coerceIn(0, max(0, scrW() - dp(120))),
            prefs.getInt("py", scrH() - dp(220)).coerceIn(0, max(0, scrH() - dp(120))))
        val handle = TextView(this).apply {
            text = "⠿"; textSize = 22f; setTextColor(Ui.DIM); setPadding(dp(8), 0, dp(12), 0)
        }
        var dx = 0f
        var dy = 0f
        handle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = lp.x - e.rawX; dy = lp.y - e.rawY }
                MotionEvent.ACTION_MOVE -> { lp.x = (e.rawX + dx).toInt(); lp.y = (e.rawY + dy).toInt(); wm.updateViewLayout(col, lp) }
                MotionEvent.ACTION_UP -> prefs.edit().putInt("px", lp.x).putInt("py", lp.y).apply()
            }
            true
        }
        selLabel = TextView(this).apply { setTextColor(Ui.TEXT); textSize = 13f; setSingleLine(true) }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(4))
            addView(handle); addView(selLabel)
        }
        col.addView(head)
        fun ab(t: String, kind: Int = Ui.SECONDARY, f: () -> Unit): Button = Ui.button(this, t, kind, true, f)
        fun row(vararg bs: Button) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(3), 0, 0)
            bs.forEach { addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(2), 0, dp(2), 0) }) }
        }
        col.addView(row(ab("Tam −") { resizeSel(-6) }, ab("Tam +") { resizeSel(6) },
            ab("Área −") { padSel(-4) }, ab("Área +") { padSel(4) }))
        col.addView(row(ab("Tecla") { pickSlot = -1; showKeyPicker() }, ab("Pad") { showPadPicker() },
            ab("Repetir") { toggleRepSel() }, ab("Ocultar") { toggleHideSel() }))
        col.addView(row(ab("Opac −") { opacityStep(-10) }, ab("Opac +") { opacityStep(10) }))
        val rb = ab("↺", Ui.DANGER) { onResetTap() }
        resetBtn = rb
        col.addView(row(ab("Todos") { sel.clear(); layout.forEach { sel.add(it.id) }; refreshSel() },
            ab("Nenhum") { sel.clear(); refreshSel() }, rb, ab("✔ Pronto", Ui.PRIMARY) { setEdit(false) }))
        wm.addView(col, lp)
        panel = col; panelLp = lp
        refreshSel()
    }

    private fun hidePanel() {
        panel?.let { rm(it) }; panel = null; panelLp = null; selLabel = null; resetBtn = null; confirmReset = false
    }

    private fun onResetTap() {
        val b = resetBtn ?: return
        if (!confirmReset) {
            confirmReset = true
            b.text = "Certeza?"
            hd.postDelayed({ confirmReset = false; resetBtn?.text = "↺" }, 3000)
            return
        }
        confirmReset = false
        b.text = "↺"
        loadPreset(presetId, true)
        save()
    }

    private fun opacityStep(d: Int) {
        val v = (prefs.getInt("opacity", 100) + d).coerceIn(20, 100)
        prefs.edit().putInt("opacity", v).apply()
        layout.forEach { applyVis(it) }
        selLabel?.text = "Opacidade $v%"
    }

    private fun toggleRepSel() {
        val bs = selBs()
        if (bs.isEmpty()) return
        val on = bs.any { !it.rep }
        bs.forEach { it.rep = on }
        save(); refreshSel()
    }

    private fun toggleHideSel() {
        val bs = selBs()
        if (bs.isEmpty()) return
        val hideThem = bs.any { !it.hidden }
        bs.forEach { it.hidden = hideThem; applyVis(it) }
        save(); refreshSel()
    }

    private fun resizeSel(d: Int) {
        selBs().forEach { b ->
            val ow = b.w
            val oh = b.hh
            b.s = (b.s + dp(d)).coerceIn(dp(12), dp(200))
            b.x += (ow - b.w) / 2; b.y += (oh - b.hh) / 2
            applyGeom(b)
        }
        save(); refreshSel()
    }

    private fun padSel(d: Int) {
        selBs().forEach { b ->
            b.pad = (b.pad + dp(d)).coerceIn(0, dp(40))
            applyGeom(b)
        }
        save(); refreshSel()
    }

    // ---------- seletor de teclas (analógico pede primeiro qual direção) ----------
    private fun showKeyPicker() {
        val bs = selBs()
        if (bs.size != 1) { selLabel?.text = "Selecione 1 botão"; return }
        val b = bs[0]
        if (b.shape == 4 && pickSlot < 0) { showSlotPicker(b); return }
        val slot = pickSlot
        hidePicker()
        val grid = GridLayout(this).apply { columnCount = 6 }
        Keys.all.forEach { k ->
            grid.addView(Ui.button(this, k.name, if (isCur(b, slot, k.code)) Ui.PRIMARY else Ui.SECONDARY, true) {
                when (slot) {
                    0 -> b.kU = k.code
                    1 -> b.kD = k.code
                    2 -> b.kL = k.code
                    3 -> b.kR = k.code
                    else -> b.key = k.code
                }
                save(); refreshSel(); hidePicker()
            }.apply { setPadding(dp(4), dp(6), dp(4), dp(6)) },
                GridLayout.LayoutParams().apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        }
        pickSlot = slot
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(8), dp(6), dp(6))
            addView(sheetTitle("Tecla") { hidePicker() }); addView(grid)
        }
        val sv = ScrollView(this).apply { background = panelBg(); addView(wrap) }
        val lp = wlp(dp(340), min(dp(340), scrH() - dp(40)), 0, 0)
        lp.gravity = Gravity.CENTER
        wm.addView(sv, lp)
        picker = sv
    }

    private fun isCur(b: Btn, slot: Int, code: Int) = when (slot) {
        0 -> b.kU == code
        1 -> b.kD == code
        2 -> b.kL == code
        3 -> b.kR == code
        else -> b.key == code
    }

    private fun showSlotPicker(b: Btn) {
        hidePicker()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = panelBg()
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }
        col.addView(sheetTitle("Analógico") { hidePicker() })
        fun item(t: String, f: () -> Unit) = Ui.actionRow(this, t) { f() }
        val names = listOf(
            "↑  ${Keys.name(b.kU)}", "↓  ${Keys.name(b.kD)}",
            "←  ${Keys.name(b.kL)}", "→  ${Keys.name(b.kR)}",
            "●  clique  ${Keys.name(b.key)}")
        names.forEachIndexed { i, t ->
            col.addView(item(t) { hidePicker(); pickSlot = if (i == 4) 4 else i; showKeyPicker() })
        }
        val lp = wlp(dp(300), WindowManager.LayoutParams.WRAP_CONTENT, 0, 0)
        lp.gravity = Gravity.CENTER
        wm.addView(col, lp)
        picker = col
    }

    private val padNames = listOf("A", "B", "X", "Y", "LB", "RB", "LT", "RT", "Back", "Start", "L3", "R3", "↑", "↓", "←", "→", "Guide")

    private fun padTxt(b: Btn): String {
        val n = padNames.getOrNull(b.gp) ?: "—"
        return if (b.shape == 4) n + " eixos " + (when (b.gpAxis) { 0 -> "E"; 2 -> "D"; else -> "—" }) else n
    }

    private fun showPadPicker() {
        val bs = selBs()
        if (bs.size != 1) { selLabel?.text = "Selecione 1 botão"; return }
        val b = bs[0]
        hidePicker()
        val items = mutableListOf<Pair<String, () -> Unit>>()
        items.add("—" to { b.gp = -1 })
        padNames.forEachIndexed { i, n -> items.add(n to { b.gp = i }) }
        if (b.shape == 4) {
            items.add("Eixos E" to { b.gpAxis = 0 })
            items.add("Eixos D" to { b.gpAxis = 2 })
            items.add("Sem eixos" to { b.gpAxis = -1 })
        }
        val grid = GridLayout(this).apply { columnCount = 5 }
        items.forEach { (name, f) ->
            grid.addView(Ui.button(this, name, Ui.SECONDARY, true) { f(); save(); refreshSel(); hidePicker() }
                .apply { setPadding(dp(4), dp(6), dp(4), dp(6)) },
                GridLayout.LayoutParams().apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(8), dp(6), dp(6))
            addView(sheetTitle("Botão do controle") { hidePicker() }); addView(grid)
        }
        val sv = ScrollView(this).apply { background = panelBg(); addView(wrap) }
        val lp = wlp(dp(340), min(dp(300), scrH() - dp(40)), 0, 0)
        lp.gravity = Gravity.CENTER
        wm.addView(sv, lp)
        picker = sv
    }

    private fun hidePicker() { picker?.let { rm(it) }; picker = null; pickSlot = -1 }
}
