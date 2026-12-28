package com.naldo.gamepad

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.max
import kotlin.math.min

/** Enquadra uma imagem no formato da capa (3:4): arrastar para mover, pinça para ampliar. */
class CropView(ctx: Context, private val bmp: Bitmap, private val fill: Int) : View(ctx) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val frame = RectF()
    private var scale = 1f
    private var tx = 0f
    private var ty = 0f
    private var minS = 1f
    private var maxS = 8f
    private var lx = 0f
    private var ly = 0f
    private var ready = false

    private val sd = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val ns = (scale * d.scaleFactor).coerceIn(minS, maxS)
            val k = ns / scale
            tx = d.focusX - (d.focusX - tx) * k
            ty = d.focusY - (d.focusY - ty) * k
            scale = ns
            clamp(); invalidate()
            return true
        }
    })

    private fun coverScale() = max(frame.width() / bmp.width, frame.height() / bmp.height)
    private fun containScale() = min(frame.width() / bmp.width, frame.height() / bmp.height)

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val fw = min(w * 0.86f, h * 0.86f * 3f / 4f)
        val fh = fw * 4f / 3f
        frame.set((w - fw) / 2f, (h - fh) / 2f, (w + fw) / 2f, (h + fh) / 2f)
        minS = containScale()
        maxS = coverScale() * 6f
        if (!ready) { fillFrame(); ready = true }
    }

    /** Imagem cobre o quadro inteiro (corta o que sobra). */
    fun fillFrame() = setScaleCentered(coverScale())

    /** Imagem inteira dentro do quadro (sobra cor de fundo). */
    fun fitAll() = setScaleCentered(containScale())

    private fun setScaleCentered(s: Float) {
        scale = s
        tx = frame.centerX() - bmp.width * s / 2f
        ty = frame.centerY() - bmp.height * s / 2f
        clamp(); invalidate()
    }

    // limites calculados em ponto flutuante podem sair invertidos por ~0,00003 quando a imagem cobre o quadro
    // exatamente; por isso ordenamos os dois extremos antes de limitar (era isso que fechava o app)
    private fun limit(v: Float, a: Float, b: Float): Float = v.coerceIn(min(a, b), max(a, b))

    private fun clamp() {
        val iw = bmp.width * scale
        val ih = bmp.height * scale
        tx = if (iw >= frame.width()) limit(tx, frame.right - iw, frame.left) else limit(tx, frame.left, frame.right - iw)
        ty = if (ih >= frame.height()) limit(ty, frame.bottom - ih, frame.top) else limit(ty, frame.top, frame.bottom - ih)
    }

    private fun centroid(e: MotionEvent, skip: Int): Pair<Float, Float> {
        var sx = 0f
        var sy = 0f
        var n = 0
        for (i in 0 until e.pointerCount) {
            if (i == skip) continue
            sx += e.getX(i); sy += e.getY(i); n++
        }
        return if (n == 0) Pair(lx, ly) else Pair(sx / n, sy / n)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        sd.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val c = centroid(e, -1); lx = c.first; ly = c.second
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val c = centroid(e, e.actionIndex); lx = c.first; ly = c.second
            }
            MotionEvent.ACTION_MOVE -> {
                val c = centroid(e, -1)
                tx += c.first - lx; ty += c.second - ly
                lx = c.first; ly = c.second
                clamp(); invalidate()
            }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF101010.toInt())
        paint.style = Paint.Style.FILL
        paint.color = fill
        c.drawRect(frame, paint)
        val m = Matrix()
        m.postScale(scale, scale)
        m.postTranslate(tx, ty)
        c.drawBitmap(bmp, m, paint)
        c.save()
        c.clipOutRect(frame)
        c.drawColor(0xAA000000.toInt())
        c.restore()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = Color.WHITE
        c.drawRect(frame, paint)
    }

    /** Gera a capa final 480x640 com o enquadramento atual. */
    fun result(): Bitmap {
        val out = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(fill)
        val k = 480f / frame.width()
        val m = Matrix()
        m.postScale(scale, scale)
        m.postTranslate(tx - frame.left, ty - frame.top)
        m.postScale(k, k)
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        c.drawBitmap(bmp, m, paint)
        return out
    }
}
