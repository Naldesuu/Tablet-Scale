package com.naldo.gamepad

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset

/**
 * Navegador do app. O controle virtual é instalado em 3 camadas, conforme o que o WebView suporta:
 *  1) script no início de cada documento (androidx.webkit DOCUMENT_START_SCRIPT);
 *  2) script inserido no HTML da página principal (interceptando o pedido);
 *  3) injeção ao começar/terminar de carregar (reforço).
 * Tela cheia: botão ⛶ (esconde a barra e as barras do Android) e pedidos de tela cheia feitos pelas próprias páginas.
 */
class BrowserActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var web: WebView
    private lateinit var url: EditText
    private lateinit var info: TextView
    private lateinit var topBar: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var frame: FrameLayout
    private lateinit var fab: TextView
    private var layer = 2
    private var blockOn = true
    private var fsMode = false
    private var inFront = false
    private var customView: View? = null
    private var customCb: WebChromeClient.CustomViewCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = getSharedPreferences("gp", MODE_PRIVATE)
        val js = GamepadJs.script(prefs.getInt("pad_id", 0))
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        Ui.style(this)
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Ui.BG)
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        val startUrl = intent.getStringExtra("url")
            ?: prefs.getString("browser_home", "")?.takeIf { it.isNotBlank() }
            ?: prefs.getString("browser_url", "https://www.google.com/")
            ?: "https://www.google.com/"
        url = EditText(this).apply {
            setSingleLine(true); textSize = 14f; hint = "Endereço ou busca"
            setTextColor(Ui.TEXT); setHintTextColor(Ui.DIM)
            background = Ui.shape(this@BrowserActivity, Ui.SURFACE2, 20)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            imeOptions = EditorInfo.IME_ACTION_GO
            setText(startUrl)
            setOnEditorActionListener { _, _, _ -> go(); true }
        }
        fun small(t: String, f: () -> Unit): View = Ui.iconButton(this, t, f).apply {
            (layoutParams as LinearLayout.LayoutParams).setMargins(dp(3), 0, dp(3), 0)
        }
        topBar.addView(small("🏠") { finish() })
        topBar.addView(url, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        topBar.addView(small("⭐") { addFav() })
        topBar.addView(small("⛶") { setFullMode(true) })
        topBar.addView(small("🎮") {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Permita a sobreposição na tela inicial do app", Toast.LENGTH_LONG).show()
            } else startForegroundService(Intent(this, OverlayService::class.java))
        })
        info = TextView(this)
        blockOn = prefs.getBoolean("adblock", true)
        web = WebView(this)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(topBar)
        content.addView(web, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        fab = TextView(this).apply {
            text = "⛶"; textSize = 18f; setTextColor(0xFFFFFFFF.toInt()); visibility = View.GONE
            background = GradientDrawable().apply { setColor(0x99171A21.toInt()); cornerRadius = dp(18).toFloat() }
            setPadding(dp(8), dp(2), dp(8), dp(2)); alpha = 0.35f; textSize = 15f
            // evita sair sem querer: precisa segurar
            setOnClickListener { Toast.makeText(this@BrowserActivity, "Segure para sair da tela cheia", Toast.LENGTH_SHORT).show() }
            setOnLongClickListener { setFullMode(false); true }
        }
        frame = FrameLayout(this)
        frame.addView(content, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        frame.addView(fab, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.END).apply { setMargins(dp(8), dp(8), dp(8), dp(8)) })
        setContentView(frame)

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            if (intent.getBooleanExtra("offline", false)) cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
            setSupportMultipleWindows(blockOn)
            javaScriptCanOpenWindowsAutomatically = !blockOn
            useWideViewPort = true
            loadWithOverviewMode = true
        }
        if (prefs.getBoolean("desktop_mode", false)) {
            web.settings.userAgentString =
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)

        // tela cheia pedida pela própria página (botão de tela cheia de jogos e vídeos)
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null) return
                if (customView != null) { callback?.onCustomViewHidden(); return }
                customView = view; customCb = callback
                frame.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                content.visibility = View.GONE
                refreshFs()
                view.requestFocus()
            }

            override fun onHideCustomView() { hideCustom() }

            // pop-ups: sem toque do usuário são bloqueados; com toque, abrem na mesma página (se não forem de anúncio)
            override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean {
                if (!blockOn) return false
                if (!isUserGesture || resultMsg == null) { Logger.log("pop-up bloqueado"); return false }
                val t = resultMsg.obj as? WebView.WebViewTransport ?: return false
                val tmp = WebView(this@BrowserActivity)
                tmp.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                        val u = r.url
                        val ok = (u.scheme == "http" || u.scheme == "https") && !AdBlock.blocked(u.host)
                        if (ok) web.loadUrl(u.toString()) else Logger.log("pop-up bloqueado: ${u.host}")
                        v.post { v.destroy() }
                        return true
                    }
                }
                t.webView = tmp
                resultMsg.sendToTarget()
                return true
            }
        }

        // escolhe a camada de injeção
        val ver = Diag.webViewVersion()
        layer = 2
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(web, js, setOf("*"))
                layer = 1
            }
        } catch (_: Throwable) { layer = 2 }
        info.text = "WebView $ver · camada $layer (" +
            (if (layer == 1) "script no início da página" else "script no HTML da página + injeção ao carregar") + ")"
        Logger.log("navegador aberto · WebView $ver · camada $layer")

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!blockOn) return false
                val u = request.url
                val sc = u.scheme ?: ""
                if (sc != "http" && sc != "https" && sc != "about" && sc != "blob" && sc != "data") {
                    Logger.log("abertura de app externo bloqueada: $sc"); return true
                }
                if (AdBlock.blocked(u.host)) { Logger.log("redirecionamento de anúncio bloqueado: ${u.host}"); return true }
                return false
            }

            override fun onPageStarted(view: WebView, u: String, favicon: Bitmap?) {
                url.setText(u)
                prefs.edit().putString("browser_url", u).apply()
                if (layer == 2) view.evaluateJavascript(js, null)
            }

            override fun onPageFinished(view: WebView, u: String) {
                if (layer == 2) view.evaluateJavascript(js, null)
            }

            override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse? {
                if (blockOn && AdBlock.blocked(req.url.host)) {
                    return WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                }
                if (layer != 2 || !req.isForMainFrame || req.method != "GET") return null
                val u = req.url.toString()
                if (!u.startsWith("http")) return null
                return try {
                    val c = URL(u).openConnection() as HttpURLConnection
                    c.instanceFollowRedirects = true
                    c.connectTimeout = 15000; c.readTimeout = 20000
                    req.requestHeaders.forEach { (k, v) -> if (!k.equals("Accept-Encoding", true)) c.setRequestProperty(k, v) }
                    CookieManager.getInstance().getCookie(u)?.let { c.setRequestProperty("Cookie", it) }
                    val ct = c.contentType ?: ""
                    if (!ct.contains("text/html", true)) { c.disconnect(); return null }
                    c.headerFields["Set-Cookie"]?.forEach { CookieManager.getInstance().setCookie(u, it) }
                    val cs = Regex("charset=([^;]+)", RegexOption.IGNORE_CASE).find(ct)?.groupValues?.get(1)?.trim() ?: "utf-8"
                    val charset = Charset.forName(cs)
                    val html = c.inputStream.readBytes().toString(charset)
                    val out = injectHtml(html, "<script>" + js + "</script>")
                    WebResourceResponse("text/html", cs, 200, "OK", emptyMap(), ByteArrayInputStream(out.toByteArray(charset)))
                } catch (_: Throwable) {
                    null
                }
            }
        }
        web.loadUrl(normalize(url.text.toString()))
    }

    // ---------- tela cheia ----------
    private fun setFullMode(on: Boolean) {
        fsMode = on
        refreshFs()
    }

    private fun hideCustom() {
        val v = customView ?: return
        frame.removeView(v)
        customView = null
        customCb?.onCustomViewHidden(); customCb = null
        content.visibility = View.VISIBLE
        refreshFs()
    }

    private fun refreshFs() {
        val fs = fsMode || customView != null
        topBar.visibility = if (fsMode) View.GONE else View.VISIBLE
        info.visibility = if (fsMode) View.GONE else View.VISIBLE
        fab.visibility = if (fsMode && customView == null) View.VISIBLE else View.GONE
        setBars(fs)
        requestedOrientation = if (fs && prefs.getBoolean("fs_landscape", false))
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (Build.VERSION.SDK_INT >= 28) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = if (fs && prefs.getBoolean("fs_cutout", true))
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
            window.attributes = lp
        }
    }

    @Suppress("DEPRECATION")
    private fun setBars(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) {
            val c = window.insetsController ?: return
            if (hide) {
                c.hide(WindowInsets.Type.systemBars())
                c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else c.show(WindowInsets.Type.systemBars())
        } else {
            window.decorView.systemUiVisibility = if (hide) {
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            } else View.SYSTEM_UI_FLAG_VISIBLE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && (fsMode || customView != null)) setBars(true)
        // barra de notificações puxada sem querer durante o jogo: fecha logo em seguida
        if (!hasFocus && inFront && (fsMode || customView != null) && prefs.getBoolean("fs_block_shade", true)) {
            web.postDelayed({
                if (inFront && !hasWindowFocus() && (fsMode || customView != null)) {
                    try { sendBroadcast(Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)) } catch (_: Throwable) {}
                }
            }, 150)
        }
    }

    // ---------- navegação ----------
    private fun addFav() {
        val list = Favs.load(this)
        val u = web.url ?: normalize(url.text.toString())
        val t = (web.title ?: u).take(40)
        list.add(Fav(System.currentTimeMillis().toString(), t, u, Favs.palette[list.size % Favs.palette.size], false, ""))
        Favs.save(this, list)
        Toast.makeText(this, "Adicionado aos favoritos (edite a capa na tela inicial)", Toast.LENGTH_LONG).show()
    }

    private fun injectHtml(html: String, tag: String): String {
        val h = Regex("<head(\\s[^>]*)?>", RegexOption.IGNORE_CASE).find(html)
            ?: Regex("<html(\\s[^>]*)?>", RegexOption.IGNORE_CASE).find(html)
        if (h != null) { val i = h.range.last + 1; return html.substring(0, i) + tag + html.substring(i) }
        return tag + html
    }

    private fun normalize(t0: String): String {
        val t = t0.trim()
        return when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            t.contains(" ") || !t.contains(".") -> "https://www.google.com/search?q=" + Uri.encode(t)
            else -> "https://$t"
        }
    }

    private fun go() { web.loadUrl(normalize(url.text.toString())) }

    override fun onResume() {
        super.onResume()
        inFront = true
        web.onResume()
        GamepadHub.web = web
        GamepadHub.browserActive = true
    }

    override fun onPause() {
        inFront = false
        GamepadHub.browserActive = false
        GamepadHub.releaseAll()
        GamepadHub.web = null
        web.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            customView != null -> hideCustom()
            fsMode -> setFullMode(false)
            web.canGoBack() -> web.goBack()
            else -> super.onBackPressed()
        }
    }
}
