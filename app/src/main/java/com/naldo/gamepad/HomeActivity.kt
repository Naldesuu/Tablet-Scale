package com.naldo.gamepad

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.drawable.GradientDrawable
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.FileOutputStream

/** Tela inicial do navegador: abrir navegador e favoritos em formato de capa. */
class HomeActivity : Activity() {
    private val reqPick = 41
    private lateinit var gridBox: LinearLayout
    private lateinit var editBtn: Button
    private var editing = false
    private var favs = mutableListOf<Fav>()

    // estado do editor de favorito
    private var editorOpen = false
    private var edPreview: ImageView? = null
    private var edBitmap: Bitmap? = null   // capa já enquadrada (480x640)
    private var edSource: Bitmap? = null   // imagem original escolhida, para reajustar o enquadramento
    private var edRemove = false
    private var edColor = 0

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.style(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(24))
        }
        root.addView(Ui.topBar(this, "Navegador"))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, dp(4)) }
        row.addView(Ui.button(this, "🌐  Abrir navegador", Ui.PRIMARY) {
            startActivity(Intent(this@HomeActivity, BrowserActivity::class.java))
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(0, 0, dp(8), 0) })
        editBtn = Ui.button(this, "✎ Editar") { editing = !editing; renderGrid() }
        row.addView(editBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(row)
        root.addView(Ui.section(this, "Favoritos"))
        gridBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(gridBox)
        setContentView(Ads.wrap(this, ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(root) }))
    }

    override fun onResume() {
        super.onResume()
        // não recarregar enquanto o editor está aberto (voltar da galeria dispara onResume)
        if (!editorOpen) {
            favs = Favs.load(this)
            renderGrid()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        renderGrid()
    }

    private fun renderGrid() {
        editBtn.text = if (editing) "✔ Concluir" else "✎ Editar"
        gridBox.removeAllViews()
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val cols = if (landscape) 4 else 2
        val m = dp(6)
        val avail = resources.displayMetrics.widthPixels - dp(32)
        val tw = avail / cols - 2 * m
        val th = tw * 4 / 3
        val items: List<Fav?> = favs.toList() + (if (editing) listOf<Fav?>(null) else emptyList())
        if (items.isEmpty()) {
            gridBox.addView(Ui.label(this, "Nenhum favorito ainda. Toque em ✎ Editar e depois em ＋.", 13f, Ui.DIM))
            return
        }
        var row: LinearLayout? = null
        items.forEachIndexed { i, f ->
            if (i % cols == 0) {
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                gridBox.addView(row)
            }
            val lp = LinearLayout.LayoutParams(tw, th).apply { setMargins(m, m, m, m) }
            row?.addView(tile(f, tw), lp)
        }
    }

    private fun tile(f: Fav?, w: Int): View {
        val box = FrameLayout(this)
        box.background = if (f == null) Ui.shape(this, Ui.SURFACE2, 16, Ui.STROKE, 1)
        else Ui.shape(this, f.color, 16)
        box.clipToOutline = true
        box.outlineProvider = ViewOutlineProvider.BACKGROUND
        val full = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        if (f == null) {
            box.addView(TextView(this).apply {
                text = "＋"; gravity = Gravity.CENTER; setTextColor(Ui.DIM); textSize = 34f
            }, full)
            box.setOnClickListener { showEditor(null) }
            return box
        }
        val cf = Favs.coverFile(this, f.id)
        if (f.cover && cf.exists()) {
            box.addView(ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageBitmap(BitmapFactory.decodeFile(cf.absolutePath))
            }, full)
        } else {
            box.addView(TextView(this).apply {
                text = f.title.take(1).uppercase(); textSize = 48f; setTextColor(0x66FFFFFF); gravity = Gravity.CENTER
            }, full)
        }
        box.addView(TextView(this).apply {
            text = f.title; textSize = 13f; setTextColor(Color.WHITE); maxLines = 2
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            ellipsize = android.text.TextUtils.TruncateAt.END
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, 0xDD000000.toInt()))
            setPadding(dp(10), dp(22), dp(10), dp(9))
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        if (editing) {
            box.addView(TextView(this).apply {
                text = "✎"; textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                background = Ui.shape(this@HomeActivity, 0xCC5B8CFF.toInt(), 16)
            }, FrameLayout.LayoutParams(dp(32), dp(32), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(8), dp(8), 0) })
        }
        box.setOnClickListener { if (editing) showEditor(f) else open(f) }
        return box
    }

    private fun open(f: Fav) {
        if (f.preset.isNotEmpty()) {
            getSharedPreferences("gp", MODE_PRIVATE).edit().putString("preset", f.preset).apply()
            OverlayService.instance?.switchPreset(f.preset)
        }
        startActivity(Intent(this, BrowserActivity::class.java).putExtra("url", f.url).putExtra("offline", f.offline))
    }

    private fun normalize(t0: String): String {
        val t = t0.trim()
        return if (t.startsWith("http://") || t.startsWith("https://")) t else "https://$t"
    }

    // ---------- editor ----------
    private fun showEditor(orig: Fav?, draft: Fav? = null) {
        val isNew = orig == null
        val f = draft ?: orig ?: Fav(System.currentTimeMillis().toString(), "", "https://",
            Favs.palette[favs.size % Favs.palette.size], false, "")
        edBitmap = null; edSource = null; edRemove = false
        edColor = f.color
        editorOpen = true
        var color = f.color
        var offline = f.offline
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(8)) }
        val title = Ui.input(this, "Título", f.title)
        val urlE = Ui.input(this, "Endereço (https://...)", f.url).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        Ui.addTo(col, title, 8); Ui.addTo(col, urlE, 4)

        col.addView(Ui.label(this, "Gamepad ao abrir", 12f, Ui.DIM).apply { setPadding(dp(2), dp(10), 0, 0) })
        val names = listOf("Não mudar") + Presets.all.map { it.name }
        val ids = listOf("") + Presets.all.map { it.id }
        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@HomeActivity, android.R.layout.simple_spinner_dropdown_item, names)
            setSelection(ids.indexOf(f.preset).coerceAtLeast(0))
        }
        col.addView(spinner)

        col.addView(Ui.label(this, "Capa", 12f, Ui.DIM).apply { setPadding(dp(2), dp(10), 0, dp(4)) })
        val iv = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(color)
        }
        edPreview = iv
        val cf = Favs.coverFile(this, f.id)
        if (f.cover && cf.exists()) iv.setImageBitmap(BitmapFactory.decodeFile(cf.absolutePath))
        col.addView(iv, LinearLayout.LayoutParams(dp(90), dp(120)))
        val cbtns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
        val bm = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, dp(6), 0) }
        cbtns.addView(Ui.button(this, "Escolher", Ui.SECONDARY, true) {
            run {
                // guarda o que foi digitado: se o sistema recriar a tela enquanto a galeria está aberta, o editor volta igual
                savePending(f, isNew, title.text.toString(), urlE.text.toString(), ids[spinner.selectedItemPosition], color)
                startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE)
                }, reqPick)
            }
        }, bm)
        cbtns.addView(Ui.button(this, "Ajustar", Ui.SECONDARY, true) {
            run {
                val sf = Favs.srcFile(this@HomeActivity, f.id)
                val src = edSource
                    ?: (if (sf.exists()) BitmapFactory.decodeFile(sf.absolutePath) else null)
                    ?: (if (!edRemove && f.cover && cf.exists()) BitmapFactory.decodeFile(cf.absolutePath) else null)
                if (src == null) toast("Escolha uma imagem primeiro")
                else showCropper(src, edColor) { out -> edBitmap = out; edRemove = false; iv.setImageBitmap(out) }
            }
        }, bm)
        cbtns.addView(Ui.button(this, "Remover", Ui.DANGER, true) { edBitmap = null; edSource = null; edRemove = true; iv.setImageDrawable(null) }, bm)
        col.addView(cbtns)

        col.addView(Ui.label(this, "Cor", 12f, Ui.DIM).apply { setPadding(dp(2), dp(10), 0, dp(4)) })
        val colors = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun paintColors() {
            colors.removeAllViews()
            Favs.palette.forEach { c ->
                colors.addView(View(this).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL; setColor(c)
                        if (c == color) setStroke(dp(3), Color.WHITE)
                    }
                    setOnClickListener { color = c; edColor = c; iv.setBackgroundColor(c); paintColors() }
                }, LinearLayout.LayoutParams(dp(30), dp(30)).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            }
        }
        paintColors()
        col.addView(colors)
        col.addView(Ui.switchRow(this, "Jogar offline quando possível", "Abra uma vez online até carregar tudo", offline) { offline = it }
            .apply { setPadding(dp(2), dp(12), dp(2), 0) })

        if (!isNew) {
            val mv = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(12), 0, 0) }
            mv.addView(Ui.button(this, "◀ Mover", Ui.SECONDARY, true) { move(f, -1) }, bm)
            mv.addView(Ui.button(this, "Mover ▶", Ui.SECONDARY, true) { move(f, 1) }, bm)
            col.addView(mv)
        }

        val b = AlertDialog.Builder(this).setTitle(if (isNew) "Novo favorito" else "Editar favorito")
            .setView(ScrollView(this).apply { addView(col) })
            .setPositiveButton("Salvar") { _, _ ->
                // procura o favorito atual pelo id (a lista pode ter sido recarregada)
                val t = favs.firstOrNull { it.id == f.id } ?: f.also { favs.add(it) }
                t.title = title.text.toString().trim().ifEmpty { "Sem título" }
                t.url = normalize(urlE.text.toString())
                t.preset = ids[spinner.selectedItemPosition]
                t.color = color
                t.offline = offline
                val bmp = edBitmap
                val file = Favs.coverFile(this, t.id)
                if (bmp != null) {
                    try {
                        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                        t.cover = true
                    } catch (_: Exception) { toast("Não consegui salvar a capa") }
                    val srcBmp = edSource
                    if (srcBmp != null) {
                        try { FileOutputStream(Favs.srcFile(this, t.id)).use { srcBmp.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
                        catch (_: Exception) {}
                    }
                } else if (edRemove) {
                    file.delete(); Favs.srcFile(this, t.id).delete(); t.cover = false
                }
                Favs.save(this, favs)
                renderGrid()
            }
            .setNegativeButton("Cancelar", null)
        if (!isNew) {
            b.setNeutralButton("Excluir") { _, _ ->
                AlertDialog.Builder(this).setTitle("Excluir \"${f.title}\"?")
                    .setPositiveButton("Excluir") { _, _ ->
                        Favs.coverFile(this, f.id).delete()
                        Favs.srcFile(this, f.id).delete()
                        favs.removeAll { it.id == f.id }
                        Favs.save(this, favs)
                        renderGrid()
                    }.setNegativeButton("Cancelar", null).show()
            }
        }
        val dlg = b.create()
        dlg.setOnDismissListener {
            getSharedPreferences("gp", MODE_PRIVATE).edit().remove("pending_fav").apply()
            editorOpen = false
            edPreview = null; edBitmap = null; edSource = null
        }
        dlg.show()
        dlg.window?.setBackgroundDrawable(Ui.shape(this, Ui.SURFACE, 20, Ui.STROKE, 1))
    }

    private fun move(f: Fav, d: Int) {
        val i = favs.indexOfFirst { it.id == f.id }
        val j = i + d
        if (i < 0 || j < 0 || j >= favs.size) return
        val item = favs.removeAt(i)
        favs.add(j, item)
        Favs.save(this, favs)
        renderGrid()
        toast("Movido")
    }

    private fun savePending(f: Fav, isNew: Boolean, t: String, u: String, preset: String, c: Int) {
        val o = JSONObject().put("id", f.id).put("new", isNew).put("t", t).put("u", u).put("p", preset).put("c", c)
        getSharedPreferences("gp", MODE_PRIVATE).edit().putString("pending_fav", o.toString()).commit()
    }

    /** Reabre o editor com o que estava digitado, caso a tela tenha sido recriada durante a escolha da imagem. */
    private fun restorePending() {
        val s = getSharedPreferences("gp", MODE_PRIVATE).getString("pending_fav", null) ?: return
        try {
            val o = JSONObject(s)
            favs = Favs.load(this)
            val isNew = o.getBoolean("new")
            val orig = if (isNew) null else favs.firstOrNull { it.id == o.getString("id") }
            if (!isNew && orig == null) return
            val draft = Fav(o.getString("id"), o.getString("t"), o.getString("u"), o.getInt("c"),
                orig?.cover ?: false, o.getString("p"))
            showEditor(orig, draft)
            Logger.log("editor de favorito restaurado depois da galeria")
        } catch (t: Throwable) {
            Logger.log("falha ao restaurar o editor (${t.javaClass.simpleName}: ${t.message})")
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != reqPick) return
        Logger.log("galeria: resultado $resultCode · editor aberto: $editorOpen")
        if (!editorOpen) restorePending()
        if (resultCode != RESULT_OK || !editorOpen) return
        val uri = data?.data ?: return
        try {
            val src = decodeFull(uri)
            if (src == null) { toast("Não consegui abrir essa imagem"); return }
            edSource = src
            showCropper(src, edColor) { out ->
                edBitmap = out; edRemove = false
                edPreview?.setImageBitmap(out)
            }
        } catch (t: Throwable) {
            Logger.log("galeria: erro ao abrir a imagem (${t.javaClass.simpleName}: ${t.message})")
            toast("Não consegui abrir essa imagem")
        }
    }

    /** Tela cheia para enquadrar a imagem no formato da capa antes de concluir. */
    private fun showCropper(bmp: Bitmap, fillColor: Int, onDone: (Bitmap) -> Unit) {
        val dlg = Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen)
        val cv = CropView(this, bmp, fillColor)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG)
        }
        root.addView(TextView(this).apply {
            text = "Arraste · pinça para ampliar"
            setTextColor(Ui.DIM); textSize = 13f; gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(4))
        })
        root.addView(cv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(8), dp(8), dp(8)) }
        fun btn(t: String, f: () -> Unit) = Ui.button(this, t, if (t == "Usar") Ui.PRIMARY else Ui.SECONDARY, true, f)
        bar.addView(btn("Cancelar") { dlg.dismiss() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        bar.addView(btn("Preencher") { cv.fillFrame() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        bar.addView(btn("Encaixar") { cv.fitAll() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        bar.addView(btn("Usar") { onDone(cv.result()); dlg.dismiss() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        root.addView(bar)
        dlg.setContentView(root)
        dlg.show()
    }

    /** Lê a imagem inteira (até ~1600 px) respeitando a rotação da foto. */
    private fun decodeFull(uri: Uri): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= 1600) s *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = s }
        val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) } ?: return null
        val rot = try {
            contentResolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (_: Exception) { 0 }
        if (rot == 0) return bmp
        val m = Matrix().apply { postRotate(rot.toFloat()) }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }
}
