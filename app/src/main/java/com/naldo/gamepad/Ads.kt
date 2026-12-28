package com.naldo.gamepad

import android.app.Activity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds

/**
 * Banner discreto no rodapé das telas do app (nunca no gamepad flutuante nem no navegador).
 * Os IDs abaixo são os de TESTE do Google: troque pelos seus no AdMob antes de publicar.
 */
object Ads {
    const val BANNER_ID = "ca-app-pub-3940256099942544/6300978111"
    private var started = false

    /** Coloca [content] em cima e o banner embaixo. Se algo falhar, devolve só o conteúdo. */
    fun wrap(act: Activity, content: View): View {
        return try {
            if (!started) { MobileAds.initialize(act) {}; started = true }
            val ad = AdView(act).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = BANNER_ID
            }
            ad.loadAd(AdRequest.Builder().build())
            val box = FrameLayout(act).apply {
                setBackgroundColor(Ui.BG)
                addView(ad, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER_HORIZONTAL))
                setPadding(0, Ui.dp(act, 4), 0, Ui.dp(act, 4))
            }
            LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
                addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
        } catch (t: Throwable) {
            Logger.log("anúncio: falhou (${t.javaClass.simpleName})")
            content
        }
    }
}
