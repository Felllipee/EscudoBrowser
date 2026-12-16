package com.example.adblock

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale

data class BlockDecision(
    val blocked: Boolean,
    val host: String,
    val reason: String = ""
)

data class BlockedRequestLog(
    val host: String,
    val url: String,
    val reason: String,
    val timestampMs: Long = System.currentTimeMillis()
)

object AdBlockEngine {

    private val adHosts: HashSet<String> = hashSetOf(
        // Google / DoubleClick / YouTube Ads
        "doubleclick.net",
        "ad.doubleclick.net",
        "stats.g.doubleclick.net",
        "cm.g.doubleclick.net",
        "securepubads.g.doubleclick.net",
        "pubads.g.doubleclick.net",
        "static.doubleclick.net",
        "googleads.g.doubleclick.net",
        "googlesyndication.com",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "afs.googlesyndication.com",
        "googleadservices.com",
        "www.googleadservices.com",
        "adservice.google.com",
        "adservice.google.com.br",
        "googletagservices.com",
        "www.googletagservices.com",
        "googletagmanager.com",
        "www.googletagmanager.com",
        "google-analytics.com",
        "www.google-analytics.com",
        "ssl.google-analytics.com",
        "analytics.google.com",
        "imasdk.googleapis.com",
        "2mdn.net",
        "s0.2mdn.net",
        "s1.2mdn.net",
        "ads.youtube.com",
        "fundingchoicesmessages.google.com",

        // Cookie Consent & CMP Networks
        "cookielaw.org",
        "cdn.cookielaw.org",
        "onetrust.com",
        "cookiebot.com",
        "consent.cookiebot.com",
        "consensu.org",
        "cookiepro.com",
        "trustarc.com",
        "consent.trustarc.com",
        "quantcast.mgr.consensu.org",
        "cmp.quantcast.com",
        "didomi.io",
        "sdk.privacy-center.org",
        "iubenda.com",
        "cdn.iubenda.com",
        "termly.io",
        "usercentrics.eu",
        "app.usercentrics.eu",
        "cookieyes.com",
        "cdn-cookieyes.com",

        // Programmatic / Exchanges / DSPs / SSPs
        "adnxs.com",
        "ib.adnxs.com",
        "acdn.adnxs.com",
        "rubiconproject.com",
        "fastlane.rubiconproject.com",
        "pixel.rubiconproject.com",
        "pubmatic.com",
        "ads.pubmatic.com",
        "hbopenbid.pubmatic.com",
        "openx.net",
        "us-u.openx.net",
        "rtb.openx.net",
        "criteo.com",
        "criteo.net",
        "static.criteo.net",
        "bidder.criteo.com",
        "casalemedia.com",
        "as-sec.casalemedia.com",
        "indexexchange.com",
        "htlb.casalemedia.com",
        "advertising.com",
        "adroll.com",
        "smartadserver.com",
        "yieldmo.com",
        "sovrn.com",
        "lijit.com",
        "33across.com",
        "triplelift.com",
        "tlx.3lift.com",
        "eb2.3lift.com",
        "spotxchange.com",
        "spotx.tv",
        "innovid.com",
        "flashtalking.com",
        "adform.net",
        "track.adform.net",
        "bidswitch.net",
        "x.bidswitch.net",
        "serving-sys.com",
        "sizmek.com",
        "mediamath.com",
        "mathtag.com",
        "turn.com",
        "contextweb.com",
        "sonobi.com",
        "rhythmone.com",
        "kargo.com",
        "undertone.com",
        "gumgum.com",
        "seedtag.com",
        "teads.tv",
        "a.teads.tv",
        "sharethrough.com",
        "nativo.com",
        "connatix.com",
        "primis.tech",
        "anyclip.com",
        "playwire.com",
        "ezoic.net",
        "mediavine.com",
        "adthrive.com",
        "raptive.com",
        "cafemedia.com",
        "buysellads.com",
        "carbonads.net",
        "srv.carbonads.net",
        "media.net",
        "contextual.media.net",
        "zedo.com",
        "exponential.com",
        "tribalfusion.com",
        "admantx.com",
        "iasds01.com",
        "adsafeprotected.com",
        "doubleverify.com",
        "moatads.com",
        "moatpixel.com",

        // Native / Clickbait / Content Recommendation Ads
        "taboola.com",
        "cdn.taboola.com",
        "trc.taboola.com",
        "outbrain.com",
        "widgets.outbrain.com",
        "log.outbrain.com",
        "mgid.com",
        "jsc.mgid.com",
        "servicer.mgid.com",
        "revcontent.com",
        "trends.revcontent.com",
        "zemanta.com",
        "dianomi.com",
        "content.ad",
        "adblade.com",

        // Pop-under / Aggressive / Redirect Ad Networks
        "popads.net",
        "c1.popads.net",
        "c2.popads.net",
        "popcash.net",
        "dc.popcash.net",
        "propellerads.com",
        "propellerclick.com",
        "adsterra.com",
        "adsterratools.com",
        "highperformanceformat.com",
        "profitabledisplaynetwork.com",
        "exoclick.com",
        "syndication.exoclick.com",
        "a.exoclick.com",
        "juicyads.com",
        "trafficjunky.com",
        "trafficjunky.net",
        "a-ads.com",
        "hilltopads.net",
        "clickadu.com",
        "monetag.com",
        "yllix.com",
        "admaven.com",
        "ad-maven.com",
        "popmyads.com",
        "bidvertiser.com",
        "revenuehits.com",
        "adcash.com",
        "acint.net",
        "alwingulla.com",
        "glimtors.com",
        "dolohen.com",
        "pushtimize.com",
        "richpush.co",
        "evadav.com",
        "galaksion.com",
        "mondiad.com",
        "trafee.com",
        "onclickmax.com",
        "onclickads.net",
        "deloton.com",
        "betterbanners.org",

        // Social & Platform Trackers / Pixels
        "connect.facebook.net",
        "pixel.facebook.com",
        "an.facebook.com",
        "graph.facebook.com",
        "ads-twitter.com",
        "static.ads-twitter.com",
        "analytics.twitter.com",
        "ads.tiktok.com",
        "analytics.tiktok.com",
        "business-api.tiktok.com",
        "tr.snapchat.com",
        "sc-static.net",
        "ads.linkedin.com",
        "px.ads.linkedin.com",
        "snap.licdn.com",
        "ads.pinterest.com",
        "ct.pinterest.com",
        "alb.reddit.com",
        "events.redditmedia.com",
        "amazon-adsystem.com",
        "aax.amazon-adsystem.com",
        "c.amazon-adsystem.com",
        "fls-na.amazon-adsystem.com",
        "bat.bing.com",
        "ads.yahoo.com",
        "gemini.yahoo.com",
        "analytics.yahoo.com",

        // Analytics / Telemetry / Fingerprinting / DMPs
        "scorecardresearch.com",
        "sb.scorecardresearch.com",
        "quantserve.com",
        "pixel.quantserve.com",
        "hotjar.com",
        "static.hotjar.com",
        "script.hotjar.com",
        "mixpanel.com",
        "api.mixpanel.com",
        "cdn.mxpnl.com",
        "amplitude.com",
        "api.amplitude.com",
        "cdn.amplitude.com",
        "segment.io",
        "api.segment.io",
        "cdn.segment.com",
        "chartbeat.com",
        "static.chartbeat.com",
        "ping.chartbeat.net",
        "newrelic.com",
        "js-agent.newrelic.com",
        "bam.nr-data.net",
        "sentry.io",
        "branch.io",
        "app.link",
        "appsflyer.com",
        "adjust.com",
        "kochava.com",
        "omtrdc.net",
        "demdex.net",
        "bluekai.com",
        "tags.bluekai.com",
        "krxd.net",
        "beacon.krxd.net",
        "rlcdn.com",
        "tapad.com",
        "pixel.tapad.com",
        "eyeota.net",
        "liveintent.com",
        "exelator.com",
        "agkn.com",
        "crwdcntrl.net",
        "adsymptotic.com",
        "skimresources.com",
        "viglink.com",
        "onesignal.com",
        "cdn.onesignal.com",
        "crazyegg.com",
        "mouseflow.com",
        "fullstory.com",
        "clarity.ms",
        "www.clarity.ms",
        "heapanalytics.com",
        "optimizely.com",
        "cdn.optimizely.com",
        "kissmetrics.com",

        // Mobile & In-App Video Ad SDK Endpoints
        "adcolony.com",
        "unityads.unity3d.com",
        "applovin.com",
        "d.applovin.com",
        "vungle.com",
        "ironsrc.com",
        "chartboost.com",
        "inmobi.com",
        "mopub.com",
        "smaato.net",
        "fyber.com",
        "startappservice.com",

        // Regional / Brazil & LatAm Ad Servers
        "ads.uol.com.br",
        "tm.uol.com.br",
        "publicidade.uol.com.br",
        "bn.uol.com.br",
        "ads.globo.com",
        "publicidade.globo.com",
        "ad.globo.com",
        "r7ads.r7.com",
        "ads.terra.com",
        "adserver.ig.com.br",
        "dynad.net",
        "lomadee.com",
        "afiliados.com.br",
        "afilio.com.br",
        "zanox.com",
        "awin1.com",
        "tradedoubler.com",
        "criteo.com.br",
        "tailtarget.com",
        "navegg.com",
        "tag.navdmp.com",

        // Anti-Adblock Script Providers
        "blockthrough.com",
        "btloader.com",
        "admiral.com",
        "getadmiral.com",
        "fuckadblock.com",

        // Crypto Miners
        "coinhive.com",
        "coin-hive.com",
        "jsecoin.com",
        "cryptoloot.pro",
        "minero.cc",
        "webminepool.com"
    )

    private val popupAndRedirectHosts: HashSet<String> = hashSetOf(
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "propellerclick.com",
        "adsterra.com",
        "highperformanceformat.com",
        "profitabledisplaynetwork.com",
        "exoclick.com",
        "juicyads.com",
        "trafficjunky.com",
        "hilltopads.net",
        "clickadu.com",
        "monetag.com",
        "admaven.com",
        "ad-maven.com",
        "popmyads.com",
        "onclickmax.com",
        "onclickads.net",
        "alwingulla.com",
        "dolohen.com",
        "deloton.com",
        "galaksion.com"
    )

    private val adSubdomainPrefixes = listOf(
        "ad.",
        "ads.",
        "adserver.",
        "adservice.",
        "adsystem.",
        "adtech.",
        "adx.",
        "track.",
        "tracker.",
        "tracking.",
        "telemetry.",
        "pixel.",
        "pixels.",
        "pop.",
        "popunder.",
        "publicidade.",
        "anuncios.",
        "metrics.",
        "beacon.",
        "prebid.",
        "hb."
    )

    private val adPathKeywords = listOf(
        "/pagead/",
        "/pagead2/",
        "/adsid/",
        "/adserver",
        "/adservice",
        "/adsbygoogle",
        "/gpt/pubads",
        "/pubads_impl",
        "/vast.xml",
        "/vast?",
        "/vpaid",
        "/prebid",
        "/popunder",
        "/pop.js",
        "/fbevents.js",
        "/gtag/js",
        "/gtm.js",
        "/analytics.js",
        "/taboola",
        "/outbrain",
        "/doubleclick",
        "/googlesyndication",
        "/amazon-adsystem",
        "/api/stats/ads",
        "/ptracking",
        "/get_midroll_info",
        "/youtubei/v1/player/ad_break",
        "/youtubei/v1/log_event",
        "ad_unit=",
        "adunit=",
        "ad_slot=",
        "correlator=",
        "gdfp_req="
    )

    fun extractHost(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return try {
            Uri.parse(url).host?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    fun isHostInDomainSet(host: String, domainSet: Set<String>): Boolean {
        if (host.isBlank() || domainSet.isEmpty()) return false
        var current = host.lowercase(Locale.ROOT)
        while (current.isNotEmpty()) {
            if (domainSet.contains(current)) return true
            val dotIndex = current.indexOf('.')
            if (dotIndex < 0) break
            current = current.substring(dotIndex + 1)
        }
        return false
    }

    fun isKnownPopupOrAdRedirect(url: String, customBlockedDomains: Set<String>): Boolean {
        val host = extractHost(url)
        if (host.isBlank()) return false
        return isHostInDomainSet(host, popupAndRedirectHosts) ||
            isHostInDomainSet(host, customBlockedDomains)
    }

    fun shouldBlockRequest(
        requestUrl: String,
        mainFrameUrl: String?,
        isMainFrame: Boolean,
        adBlockEnabled: Boolean,
        customBlockedDomains: Set<String>,
        whitelistedDomains: Set<String>
    ): BlockDecision {
        if (!adBlockEnabled) return BlockDecision(blocked = false, host = extractHost(requestUrl))

        val lowerUrl = requestUrl.lowercase(Locale.ROOT)
        if (!lowerUrl.startsWith("http://") && !lowerUrl.startsWith("https://")) {
            return BlockDecision(blocked = false, host = "")
        }

        val requestHost = extractHost(lowerUrl)
        if (requestHost.isBlank()) return BlockDecision(blocked = false, host = "")

        val mainHost = extractHost(mainFrameUrl)
        if (mainHost.isNotBlank() && isHostInDomainSet(mainHost, whitelistedDomains)) {
            return BlockDecision(blocked = false, host = requestHost)
        }

        if (isHostInDomainSet(requestHost, customBlockedDomains)) {
            return BlockDecision(blocked = true, host = requestHost, reason = "Domínio personalizado")
        }

        if (isHostInDomainSet(requestHost, popupAndRedirectHosts)) {
            return BlockDecision(blocked = true, host = requestHost, reason = "Rede de pop-up/redirect")
        }

        if (isMainFrame) {
            return BlockDecision(blocked = false, host = requestHost)
        }

        // YouTube & YouTube Music video ad stream heuristic (never block normal videoplayback)
        if (requestHost.endsWith("googlevideo.com") &&
            (lowerUrl.contains("&oad=") || lowerUrl.contains("?oad=") ||
                lowerUrl.contains("&adformat=") || lowerUrl.contains("&ctier=l"))
        ) {
            return BlockDecision(blocked = true, host = requestHost, reason = "Anúncio de vídeo YouTube")
        }

        // 1. Exact or parent domain match in built-in ad/tracker/CMP list
        if (isHostInDomainSet(requestHost, adHosts)) {
            return BlockDecision(blocked = true, host = requestHost, reason = "Rede de anúncios / rastreador")
        }

        // 2. Ad/tracking subdomain prefix heuristic
        val isSameExactHost = mainHost.isNotBlank() && requestHost == mainHost
        if (!isSameExactHost) {
            for (prefix in adSubdomainPrefixes) {
                if (requestHost.startsWith(prefix)) {
                    return BlockDecision(blocked = true, host = requestHost, reason = "Subdomínio de anúncio")
                }
            }
        }

        // 3. Path & query heuristic for ad scripts, YouTube ad_break, VAST & beacons
        for (keyword in adPathKeywords) {
            if (lowerUrl.contains(keyword)) {
                return BlockDecision(blocked = true, host = requestHost, reason = "Script / anúncio bloqueado")
            }
        }

        return BlockDecision(blocked = false, host = requestHost)
    }

    fun createEmptyBlockedResponse(requestUrl: String): WebResourceResponse {
        val lower = requestUrl.lowercase(Locale.ROOT)
        val mimeType = when {
            lower.endsWith(".js") || lower.contains(".js?") -> "application/javascript"
            lower.endsWith(".css") || lower.contains(".css?") -> "text/css"
            lower.endsWith(".json") || lower.contains(".json?") -> "application/json"
            else -> "text/plain"
        }
        val payload = when (mimeType) {
            "application/javascript" -> "/* blocked by EscudoWeb */".toByteArray()
            "application/json" -> "{}".toByteArray()
            else -> ByteArray(0)
        }
        return WebResourceResponse(
            mimeType,
            "utf-8",
            200,
            "OK",
            mapOf("Access-Control-Allow-Origin" to "*"),
            ByteArrayInputStream(payload)
        )
    }
}
