package com.naldo.gamepad

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/** Sistema visual do app: cores, formas e componentes reutilizados em todas as telas e na barra flutuante. */
object Ui {
    val BG = 0xFF0E1015.toInt()
    val SURFACE = 0xFF171A21.toInt()
    val SURFACE2 = 0xFF222733.toInt()
    val STROKE = 0xFF2B3140.toInt()
    val TEXT = 0xFFECEFF5.toInt()
    val DIM = 0xFF8A93A6.toInt()
    val ACCENT = 0xFF5B8CFF.toInt()
    val OK = 0xFF3DDC97.toInt()
    val WARN = 0xFFFFB454.toInt()
    val BAD = 0xFFFF5C6C.toInt()

    const val PRIMARY = 0
    const val SECONDARY = 1
    const val GHOST = 2
    const val DANGER = 3

    private val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
    private val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

    fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun style(act: Activity) {
        act.window.statusBarColor = BG
        act.window.navigationBarColor = BG
    }

    fun shape(ctx: Context, color: Int, radiusDp: Int, strokeColor: Int = 0, strokeDp: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(ctx, radiusDp).toFloat()
            if (strokeDp > 0) setStroke(dp(ctx, strokeDp), strokeColor)
        }

    fun ripple(content: Drawable?): RippleDrawable =
        RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, if (content == null) ColorDrawable(Color.WHITE) else null)

    // ---------- texto ----------
    fun label(ctx: Context, t: String, sp: Float = 14f, color: Int = TEXT, bold: Boolean = false): TextView =
        TextView(ctx).apply {
            text = t; textSize = sp; setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    fun section(ctx: Context, t: String): TextView = label(ctx, t.uppercase(), 11f, DIM, true).apply {
        letterSpacing = 0.1f
        setPadding(dp(ctx, 4), dp(ctx, 20), 0, dp(ctx, 8))
    }

    fun twoLines(head: String, sub: String): SpannableString {
        val s = SpannableString("$head\n$sub")
        s.setSpan(StyleSpan(Typeface.BOLD), 0, head.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        s.setSpan(RelativeSizeSpan(1.1f), 0, head.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (sub.isNotEmpty()) {
            s.setSpan(ForegroundColorSpan(DIM), head.length + 1, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            s.setSpan(RelativeSizeSpan(0.85f), head.length + 1, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return s
    }

    // ---------- contêineres ----------
    fun card(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = shape(ctx, SURFACE, 16, STROKE, 1)
        setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12))
    }

    fun addTo(parent: LinearLayout, v: View, bottomDp: Int = 12) {
        parent.addView(v, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(parent.context, bottomDp) })
    }

    fun divider(ctx: Context): View = View(ctx).apply {
        setBackgroundColor(STROKE)
        layoutParams = LinearLayout.LayoutParams(MATCH, 1)
    }

    fun topBar(act: Activity, title: String): View {
        val ctx: Context = act
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(ctx, 6))
        }
        row.addView(iconButton(ctx, "←") { act.finish() })
        row.addView(label(ctx, title, 20f, TEXT, true).apply { setPadding(dp(ctx, 12), 0, 0, 0) })
        return row
    }

    // ---------- botões ----------
    fun button(ctx: Context, text: String, kind: Int = SECONDARY, small: Boolean = false, onClick: () -> Unit): Button =
        Button(ctx).apply {
            this.text = text
            isAllCaps = false
            textSize = if (small) 12f else 14f
            typeface = Typeface.DEFAULT_BOLD
            minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
            stateListAnimator = null
            val fill = when (kind) { PRIMARY -> ACCENT; DANGER -> 0x33FF5C6C; GHOST -> Color.TRANSPARENT; else -> SURFACE2 }
            val fg = when (kind) { PRIMARY -> Color.WHITE; DANGER -> BAD; else -> TEXT }
            setTextColor(fg)
            background = ripple(shape(ctx, fill, if (small) 10 else 12, if (kind == GHOST) STROKE else 0, if (kind == GHOST) 1 else 0))
            val ph = dp(ctx, if (small) 10 else 16)
            val pv = dp(ctx, if (small) 7 else 12)
            setPadding(ph, pv, ph, pv)
            setOnClickListener { onClick() }
        }

    fun iconButton(ctx: Context, glyph: String, onClick: () -> Unit): TextView = TextView(ctx).apply {
        text = glyph; textSize = 17f; setTextColor(TEXT); gravity = Gravity.CENTER
        background = ripple(shape(ctx, SURFACE2, 20))
        layoutParams = LinearLayout.LayoutParams(dp(ctx, 40), dp(ctx, 40))
        setOnClickListener { onClick() }
    }

    fun chip(ctx: Context, t: String, state: Int): TextView = TextView(ctx).apply {
        val dot = when (state) { 1 -> OK; 2 -> WARN; else -> 0xFF5A6275.toInt() }
        val sp = SpannableString("●  $t")
        sp.setSpan(ForegroundColorSpan(dot), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        text = sp; textSize = 12f; setTextColor(TEXT); gravity = Gravity.CENTER
        background = shape(ctx, SURFACE2, 20)
        setPadding(dp(ctx, 10), dp(ctx, 7), dp(ctx, 10), dp(ctx, 7))
    }

    fun input(ctx: Context, hint: String, value: String): EditText = EditText(ctx).apply {
        this.hint = hint
        setText(value)
        setSingleLine(true)
        setTextColor(TEXT); setHintTextColor(DIM); textSize = 14f
        background = shape(ctx, SURFACE2, 12)
        setPadding(dp(ctx, 14), dp(ctx, 11), dp(ctx, 14), dp(ctx, 11))
    }

    // ---------- linhas de lista ----------
    fun actionRowT(ctx: Context, title: String, sub: String? = null, danger: Boolean = false, onClick: () -> Unit): Pair<View, TextView> {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ctx, 4), dp(ctx, 12), dp(ctx, 4), dp(ctx, 12))
            background = ripple(null)
        }
        val tx = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val t = label(ctx, title, 14f, if (danger) BAD else TEXT)
        tx.addView(t)
        if (sub != null) tx.addView(label(ctx, sub, 12f, DIM))
        row.addView(tx, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(label(ctx, "›", 20f, DIM))
        row.setOnClickListener { onClick() }
        return Pair(row, t)
    }

    fun actionRow(ctx: Context, title: String, sub: String? = null, danger: Boolean = false, onClick: () -> Unit): View =
        actionRowT(ctx, title, sub, danger, onClick).first

    /** Ação destrutiva: pede um segundo toque (3 s) para confirmar. */
    fun confirmRow(ctx: Context, title: String, sub: String?, hd: Handler, onConfirm: () -> Unit): View {
        val (row, t) = actionRowT(ctx, title, sub, true) {}
        var armed = false
        row.setOnClickListener {
            if (!armed) {
                armed = true
                t.text = "Toque de novo para confirmar"; t.setTextColor(WARN)
                hd.postDelayed({ armed = false; t.text = title; t.setTextColor(BAD) }, 3000)
            } else { armed = false; onConfirm() }
        }
        return row
    }

    fun styleSwitch(s: Switch) {
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        s.thumbTintList = ColorStateList(states, intArrayOf(ACCENT, 0xFFB7BECC.toInt()))
        s.trackTintList = ColorStateList(states, intArrayOf(0x665B8CFF, 0xFF3A4152.toInt()))
    }

    fun switchRow(ctx: Context, title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ctx, 4), dp(ctx, 10), dp(ctx, 4), dp(ctx, 10))
        }
        val tx = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        tx.addView(label(ctx, title))
        if (sub != null) tx.addView(label(ctx, sub, 12f, DIM))
        row.addView(tx, LinearLayout.LayoutParams(0, WRAP, 1f))
        val sw = Switch(ctx).apply { isChecked = checked; setOnCheckedChangeListener { _, c -> onChange(c) } }
        styleSwitch(sw)
        row.addView(sw)
        row.setOnClickListener { sw.toggle() }
        return row
    }

    fun seekRow(ctx: Context, title: String, lo: Int, hi: Int, cur: Int, fmt: (Int) -> String, onChange: (Int) -> Unit): View {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(ctx, 4), dp(ctx, 10), dp(ctx, 4), dp(ctx, 2))
        }
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val v = label(ctx, fmt(cur), 13f, ACCENT, true)
        head.addView(label(ctx, title), LinearLayout.LayoutParams(0, WRAP, 1f))
        head.addView(v)
        val sb = SeekBar(ctx).apply {
            max = hi - lo
            progress = cur - lo
            progressTintList = ColorStateList.valueOf(ACCENT)
            thumbTintList = ColorStateList.valueOf(ACCENT)
            progressBackgroundTintList = ColorStateList.valueOf(0xFF3A4152.toInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    val x = p + lo
                    v.text = fmt(x)
                    if (fromUser) onChange(x)
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        box.addView(head)
        box.addView(sb)
        return box
    }

    fun pickRow(ctx: Context, title: String, selected: Boolean, sub: String? = null, onClick: () -> Unit): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ctx, 10), dp(ctx, 10), dp(ctx, 10), dp(ctx, 10))
            background = ripple(if (selected) shape(ctx, 0x335B8CFF, 12) else null)
        }
        row.addView(label(ctx, if (selected) "●" else "○", 15f, if (selected) ACCENT else DIM),
            LinearLayout.LayoutParams(dp(ctx, 26), WRAP))
        val tx = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        tx.addView(label(ctx, title, 14f, TEXT, selected))
        if (sub != null) tx.addView(label(ctx, sub, 12f, DIM))
        row.addView(tx, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.setOnClickListener { onClick() }
        return row
    }

    fun optionList(ctx: Context, options: List<Pair<String, String?>>, selected: Int, onSelect: (Int) -> Unit): LinearLayout {
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        fun render(sel: Int) {
            box.removeAllViews()
            options.forEachIndexed { i, o ->
                box.addView(pickRow(ctx, o.first, i == sel, o.second) { onSelect(i); render(i) })
            }
        }
        render(selected)
        return box
    }
}
