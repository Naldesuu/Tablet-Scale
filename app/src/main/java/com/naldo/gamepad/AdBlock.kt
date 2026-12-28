package com.naldo.gamepad

/** Lista simples de domínios de anúncios e pop-ups (bloqueio por domínio, incluindo subdomínios). */
object AdBlock {
    private val hosts = hashSetOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
        "pagead2.googlesyndication.com", "tpc.googlesyndication.com", "2mdn.net", "moatads.com",
        "adnxs.com", "adsrvr.org", "adform.net", "criteo.com", "criteo.net", "rubiconproject.com",
        "pubmatic.com", "openx.net", "casalemedia.com", "indexww.com", "amazon-adsystem.com",
        "taboola.com", "outbrain.com", "revcontent.com", "mgid.com", "zemanta.com", "smartadserver.com",
        "popads.net", "popcash.net", "propellerads.com", "propellerclick.com", "exoclick.com",
        "exosrv.com", "juicyads.com", "trafficjunky.net", "adsterra.com", "adsterratools.com",
        "onclickads.net", "clickadu.com", "hilltopads.net", "richpush.co", "pushame.com",
        "adcash.com", "bidvertiser.com", "yllix.com", "a-ads.com", "coinzilla.io", "adskeeper.com",
        "admaven.com", "ad-maven.com", "mondiad.com", "monetag.com", "profitablegatecpm.com",
        "highperformanceformat.com", "effectivegatecpm.com", "displayvertising.com", "tsyndicate.com",
        "yandexadexchange.net", "an.yandex.ru", "adriver.ru", "ads.yahoo.com", "advertising.com",
        "serving-sys.com", "sharethrough.com", "teads.tv", "33across.com", "lijit.com", "sovrn.com",
        "media.net", "contextweb.com", "quantserve.com", "scorecardresearch.com", "adition.com",
        "admob.com", "applovin.com", "unityads.unity3d.com", "ads.mopub.com", "inmobi.com",
        "chartboost.com", "vungle.com", "ironsrc.com", "supersonicads.com"
    )

    fun blocked(host: String?): Boolean {
        if (host.isNullOrEmpty()) return false
        var h = host.lowercase()
        while (true) {
            if (h in hosts) return true
            val i = h.indexOf('.')
            if (i < 0 || i == h.length - 1) return false
            h = h.substring(i + 1)
        }
    }
}
