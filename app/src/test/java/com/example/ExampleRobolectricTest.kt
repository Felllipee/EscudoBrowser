package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.adblock.AdBlockEngine
import com.example.adblock.UrlHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("EscudoWeb", appName)
    }

    @Test
    fun `ad block engine blocks known ad networks and trackers`() {
        val doubleClick = AdBlockEngine.shouldBlockRequest(
            requestUrl = "https://securepubads.g.doubleclick.net/tag/js/gpt.js",
            mainFrameUrl = "https://g1.globo.com",
            isMainFrame = false,
            adBlockEnabled = true,
            customBlockedDomains = emptySet(),
            whitelistedDomains = emptySet()
        )
        assertTrue(doubleClick.blocked)

        val subdomainAd = AdBlockEngine.shouldBlockRequest(
            requestUrl = "https://ads.example.org/banner.js",
            mainFrameUrl = "https://noticias.com",
            isMainFrame = false,
            adBlockEnabled = true,
            customBlockedDomains = emptySet(),
            whitelistedDomains = emptySet()
        )
        assertTrue(subdomainAd.blocked)

        val legitimateAsset = AdBlockEngine.shouldBlockRequest(
            requestUrl = "https://noticias.com/assets/main.css",
            mainFrameUrl = "https://noticias.com",
            isMainFrame = false,
            adBlockEnabled = true,
            customBlockedDomains = emptySet(),
            whitelistedDomains = emptySet()
        )
        assertFalse(legitimateAsset.blocked)
    }

    @Test
    fun `ad block engine respects whitelist and custom blocks`() {
        val whitelisted = AdBlockEngine.shouldBlockRequest(
            requestUrl = "https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js",
            mainFrameUrl = "https://trusted.com/article",
            isMainFrame = false,
            adBlockEnabled = true,
            customBlockedDomains = emptySet(),
            whitelistedDomains = setOf("trusted.com")
        )
        assertFalse(whitelisted.blocked)

        val customBlocked = AdBlockEngine.shouldBlockRequest(
            requestUrl = "https://annoying-promo.net/script.js",
            mainFrameUrl = "https://example.com",
            isMainFrame = false,
            adBlockEnabled = true,
            customBlockedDomains = setOf("annoying-promo.net"),
            whitelistedDomains = emptySet()
        )
        assertTrue(customBlocked.blocked)
    }

    @Test
    fun `url helper normalizes pasted text and domains`() {
        assertEquals(
            "https://exemplo.com.br/pagina",
            UrlHelper.normalizeInputToUrl("Confira esse link: https://exemplo.com.br/pagina muito bom")
        )
        assertEquals(
            "https://youtube.com",
            UrlHelper.normalizeInputToUrl("youtube.com")
        )
        assertEquals(
            "https://duckduckgo.com/?q=noticias+hoje",
            UrlHelper.normalizeInputToUrl("noticias hoje")
        )
    }

    @Test
    fun `ad block engine blocks youtube and youtube music ads while allowing playback`() {
        val ytAdBreak = AdBlockEngine.shouldBlockRequest(
            requestUrl = "https://m.youtube.com/youtubei/v1/player/ad_break?key=123",
            mainFrameUrl = "https://m.youtube.com/watch?v=abc",
            isMainFrame = false,
            adBlockEnabled = true,
            customBlockedDomains = emptySet(),
            whitelistedDomains = emptySet()
        )
        assertTrue(ytAdBreak.blocked)

        val ytMusicStats = AdBlockEngine.shouldBlockRequest(
            requestUrl = "https://music.youtube.com/api/stats/ads?v=123",
            mainFrameUrl = "https://music.youtube.com",
            isMainFrame = false,
            adBlockEnabled = true,
            customBlockedDomains = emptySet(),
            whitelistedDomains = emptySet()
        )
        assertTrue(ytMusicStats.blocked)

        val ytVideoAdStream = AdBlockEngine.shouldBlockRequest(
            requestUrl = "https://rr3---sn-abc.googlevideo.com/videoplayback?expire=1&oad=123&ctier=L",
            mainFrameUrl = "https://m.youtube.com/watch?v=abc",
            isMainFrame = false,
            adBlockEnabled = true,
            customBlockedDomains = emptySet(),
            whitelistedDomains = emptySet()
        )
        assertTrue(ytVideoAdStream.blocked)

        val legitimateStream = AdBlockEngine.shouldBlockRequest(
            requestUrl = "https://rr3---sn-abc.googlevideo.com/videoplayback?expire=1&itag=18",
            mainFrameUrl = "https://m.youtube.com/watch?v=abc",
            isMainFrame = false,
            adBlockEnabled = true,
            customBlockedDomains = emptySet(),
            whitelistedDomains = emptySet()
        )
        assertFalse(legitimateStream.blocked)

        val cookieBanner = AdBlockEngine.shouldBlockRequest(
            requestUrl = "https://cdn.cookielaw.org/scripttemplates/otSDKStub.js",
            mainFrameUrl = "https://noticias.com",
            isMainFrame = false,
            adBlockEnabled = true,
            customBlockedDomains = emptySet(),
            whitelistedDomains = emptySet()
        )
        assertTrue(cookieBanner.blocked)
    }

    @Test
    fun `cloud sync models have safe defaults and deterministic bookmark document ids`() {
        val profile = com.example.data.CloudUserProfileSync()
        assertTrue(profile.adBlockEnabled)
        assertEquals(0L, profile.totalAdsBlockedAllTime)

        val bookmark = com.example.data.CloudBookmark()
        assertEquals("", bookmark.id)
        assertEquals(0L, bookmark.sortOrder)

        val id1 = com.example.data.CloudSyncRepository.bookmarkIdForUrl("https://m.youtube.com")
        val id2 = com.example.data.CloudSyncRepository.bookmarkIdForUrl(" https://m.youtube.com ")
        val id3 = com.example.data.CloudSyncRepository.bookmarkIdForUrl("https://music.youtube.com")
        assertEquals(id1, id2)
        assertEquals(28, id1.length)
        assertFalse(id1 == id3)
        assertTrue(profile.smartCacheEnabled)
        assertTrue(profile.syncTabsEnabled)
        assertTrue(profile.syncBookmarksEnabled)
        assertTrue(profile.syncHistoryEnabled)
        assertTrue(profile.syncSettingsEnabled)
        assertTrue(com.example.data.GoogleServicesCatalog.services.size >= 8)
    }

    @Test
    fun `nexus ocr narrator helpers detect url and clean comic dialogue`() {
        assertTrue(com.example.ocr.NexusOcrNarrator.isNexusToonsUrl("https://nexustoons.com/manga/solo"))
        assertTrue(com.example.ocr.NexusOcrNarrator.isNexusToonsUrl("https://nexustoon.com/capitulo-1"))
        assertTrue(com.example.ocr.NexusOcrNarrator.isNexusToonsUrl("https://nexusmangas.com/ler/10"))
        assertTrue(com.example.ocr.NexusOcrNarrator.isNexusToonsUrl("https://reader.nexustoons.com/cap-12"))
        assertTrue(com.example.ocr.NexusOcrNarrator.isNexusToonsUrl("https://crystalcomics.com/capitulo-1"))
        assertTrue(com.example.ocr.NexusOcrNarrator.isNexusToonsUrl("https://rystalcomics.com/ler/2"))
        assertTrue(com.example.ocr.NexusOcrNarrator.isNexusToonsUrl("https://leitor.site/cap-1", "NexusToons - Capítulo 5"))
        assertFalse(com.example.ocr.NexusOcrNarrator.isNexusToonsUrl("https://example.com"))
        assertTrue(com.example.ocr.NexusOcrUiState().isReaderAvailable)

        assertEquals(
            "Vamos vencer juntos!",
            com.example.ocr.NexusOcrNarrator.cleanOcrText("Vamos ven-\ncer   juntos!")
        )
        assertEquals(
            "olámundo123",
            com.example.ocr.NexusOcrNarrator.normalizeDedupeKey("Olá, Mundo! 123")
        )
        assertTrue(com.example.ocr.NexusOcrNarrator.isReadableDialogue("Capítulo 1: O início"))
        assertFalse(com.example.ocr.NexusOcrNarrator.isReadableDialogue("123"))
        assertFalse(com.example.ocr.NexusOcrNarrator.isReadableDialogue("!?"))

        val boxes = com.example.ocr.NexusOcrNarrator.parseImageBoundsJson("[[0.05,0.15,0.95,0.85]]")
        assertEquals(1, boxes.size)
        assertTrue(com.example.ocr.NexusOcrNarrator.isCenterInsideAnyImageBox(0.5f, 0.5f, boxes))
        assertFalse(com.example.ocr.NexusOcrNarrator.isCenterInsideAnyImageBox(0.5f, 0.05f, boxes))
        assertTrue(com.example.ocr.NexusOcrNarrator.isBoxInsideOrNearAnyImage(0.02f, 0.13f, 0.40f, 0.30f, boxes))

        assertTrue(com.example.ocr.NexusOcrNarrator.shouldIgnoreWatermarkOrCredit("crytal rystalcomics.com guerra contra todos os buxas"))
        assertTrue(com.example.ocr.NexusOcrNarrator.shouldIgnoreWatermarkOrCredit("CrystalComics.com"))
        assertTrue(com.example.ocr.NexusOcrNarrator.shouldIgnoreWatermarkOrCredit("Guerra contra todos os bruxas!"))
        assertFalse(com.example.ocr.NexusOcrNarrator.shouldIgnoreWatermarkOrCredit("Você está pronto para a batalha?"))
        assertEquals(
            "Eu nunca vou desistir!",
            com.example.ocr.NexusOcrNarrator.cleanOcrText(
                com.example.ocr.NexusOcrNarrator.stripIgnoredWatermarks(
                    listOf("rystalcomics.com", "Eu nunca vou desistir!", "guerra contra todos os buxas")
                )
            )
        )
    }

    @Test
    fun `browser cache manager formats sizes in pt-BR`() {
        assertEquals("0 KB", com.example.data.BrowserCacheManager.formatByteSize(0L))
        assertEquals("512 KB", com.example.data.BrowserCacheManager.formatByteSize(512L * 1024L))
        assertTrue(com.example.data.BrowserCacheManager.formatByteSize(2L * 1024L * 1024L).contains("MB"))
    }

    @Test
    fun `gemini comic vision translator parses multilingual json, filters watermarks and normalizes boxes`() {
        val sampleJson = """
            {
              "segments": [
                {
                  "originalText": "もう逃げられないぞ！",
                  "translatedPt": "Você não pode mais fugir!",
                  "sourceLanguage": "ja",
                  "writingStyle": "artistic_sfx",
                  "left": 100,
                  "top": 200,
                  "right": 450,
                  "bottom": 360
                },
                {
                  "originalText": "잠깐만 기다려!",
                  "translatedPt": "Espere um pouco!",
                  "sourceLanguage": "ko",
                  "writingStyle": "handwritten",
                  "left": 500,
                  "top": 380,
                  "right": 820,
                  "bottom": 500
                },
                {
                  "originalText": "rystalcomics.com guerra contra todos os buxas",
                  "translatedPt": "rystalcomics.com guerra contra todos os buxas",
                  "sourceLanguage": "pt",
                  "writingStyle": "sign",
                  "left": 200,
                  "top": 600,
                  "right": 700,
                  "bottom": 680
                },
                {
                  "originalText": "Menu",
                  "translatedPt": "Menu",
                  "sourceLanguage": "en",
                  "writingStyle": "sign",
                  "left": 900,
                  "top": 20,
                  "right": 980,
                  "bottom": 70
                }
              ]
            }
        """.trimIndent()

        val imageBounds = listOf(
            com.example.ocr.ImageRectFraction(left = 0.05f, top = 0.15f, right = 0.95f, bottom = 0.85f)
        )

        val parsed = com.example.ocr.GeminiComicVisionTranslator.parseStructuredSegmentsJson(
            jsonString = sampleJson,
            imageBounds = imageBounds
        )

        assertEquals(2, parsed.size)
        assertEquals("Você não pode mais fugir!", parsed[0].text)
        assertEquals("もう逃げられないぞ！", parsed[0].originalText)
        assertEquals("ja", parsed[0].sourceLanguage)
        assertEquals(0.1f, parsed[0].leftFraction, 0.001f)
        assertEquals(0.2f, parsed[0].topFraction, 0.001f)
        assertEquals(
            "JA → PT",
            com.example.ocr.GeminiComicVisionTranslator.formatLanguageBadge(parsed[0].sourceLanguage)
        )
        assertEquals(
            "Estilizado / SFX",
            com.example.ocr.GeminiComicVisionTranslator.formatStyleLabel(parsed[0].writingStyle)
        )

        assertEquals("Espere um pouco!", parsed[1].text)
        assertEquals(
            "KO → PT",
            com.example.ocr.GeminiComicVisionTranslator.formatLanguageBadge(parsed[1].sourceLanguage)
        )
        assertEquals(
            "Manuscrito",
            com.example.ocr.GeminiComicVisionTranslator.formatStyleLabel(parsed[1].writingStyle)
        )
    }

    @Test
    fun `ocr watermark filter, overlay exclusion, edge clipping and bubble merge behave accurately`() {
        // Watermark OCR typos and line-wrapped parts must be ignored
        assertTrue(com.example.ocr.NexusOcrNarrator.shouldIgnoreWatermarkOrCredit("rystalcornics.com"))
        assertTrue(com.example.ocr.NexusOcrNarrator.shouldIgnoreWatermarkOrCredit("guerra contra todos"))
        assertTrue(com.example.ocr.NexusOcrNarrator.shouldIgnoreWatermarkOrCredit("os buxas"))
        assertTrue(com.example.ocr.NexusOcrNarrator.shouldIgnoreWatermarkOrCredit("Todos 0s bux4s"))
        assertEquals(
            "",
            com.example.ocr.NexusOcrNarrator.stripIgnoredWatermarks(
                listOf("crytal rystalcomics.com", "guerra contra todos", "os buxas")
            )
        )

        // App UI chrome phrases must be ignored
        assertTrue(com.example.ocr.NexusOcrNarrator.isAppUiChromeText("IA requer App Check oficial • Usando OCR local"))

        // Merge split lines inside the same speech bubble
        val splitBubble = listOf(
            com.example.ocr.OcrTextSegment(
                text = "Eu te vejo",
                normalizedKey = "eutevejo",
                leftFraction = 0.20f,
                topFraction = 0.30f,
                rightFraction = 0.45f,
                bottomFraction = 0.34f
            ),
            com.example.ocr.OcrTextSegment(
                text = "ali na esquina!",
                normalizedKey = "alinaesquina",
                leftFraction = 0.19f,
                topFraction = 0.35f,
                rightFraction = 0.46f,
                bottomFraction = 0.39f
            )
        )
        val merged = com.example.ocr.NexusOcrNarrator.mergeAdjacentBubbleSegments(splitBubble)
        assertEquals(1, merged.size)
        assertEquals("Eu te vejo ali na esquina!", merged[0].text)

        // Overlay exclusion & bottom-edge clipped deferral
        val bottomLeftPill = com.example.ocr.ImageRectFraction(0.03f, 0.86f, 0.78f, 0.96f)
        val candidates = listOf(
            merged[0],
            com.example.ocr.OcrTextSegment(
                text = "Texto da barrinha inferior",
                normalizedKey = "textodabarrinhainferior",
                leftFraction = 0.06f,
                topFraction = 0.87f,
                rightFraction = 0.72f,
                bottomFraction = 0.94f
            ),
            com.example.ocr.OcrTextSegment(
                text = "Frase cortada na borda",
                normalizedKey = "frasecortadanaborda",
                leftFraction = 0.25f,
                topFraction = 0.92f,
                rightFraction = 0.70f,
                bottomFraction = 0.98f
            )
        )
        val filtered = com.example.ocr.NexusOcrNarrator.filterSegmentsForViewportAndChrome(
            segments = candidates,
            canScrollUp = true,
            canScrollDown = true,
            exclusionRects = listOf(bottomLeftPill)
        )
        assertEquals(1, filtered.size)
        assertEquals("Eu te vejo ali na esquina!", filtered[0].text)

        // Fuzzy deduplication prevents re-reading overlapping bubbles after scrolling
        assertTrue(
            com.example.ocr.NexusOcrNarrator.wasKeyRecentlySpoken(
                "eutevejoalinaesquina",
                listOf("eutevejoalinaesquinaagora")
            )
        )
    }

    @Test
    fun `comic bubble ocr processor fixes uppercase font glitches and supports rtl sorting`() {
        assertEquals(
            "Eu te vejo ali!",
            com.example.ocr.ComicBubbleOcrProcessor.normalizeComicSpeechText("| EU TE VEJ0 ALl ! |")
        )
        assertEquals(
            "Isso é meu fim...",
            com.example.ocr.ComicBubbleOcrProcessor.normalizeComicSpeechText("lSSO É MEU FlM...")
        )
        assertEquals(
            "Vamos vencer agora!",
            com.example.ocr.ComicBubbleOcrProcessor.pickBetterOcrText(
                stage1 = "Vamos vencr",
                stage2 = "Vamos vencer agora!"
            )
        )

        val rightBubble = com.example.ocr.OcrTextSegment(
            text = "Primeiro na direita",
            normalizedKey = "primeironadireita",
            leftFraction = 0.60f,
            topFraction = 0.20f,
            rightFraction = 0.90f,
            bottomFraction = 0.30f
        )
        val leftBubble = com.example.ocr.OcrTextSegment(
            text = "Segundo na esquerda",
            normalizedKey = "segundonaesquerda",
            leftFraction = 0.10f,
            topFraction = 0.21f,
            rightFraction = 0.40f,
            bottomFraction = 0.31f
        )
        val ltr = com.example.ocr.ComicBubbleOcrProcessor.sortReadingOrder(
            listOf(rightBubble, leftBubble),
            mangaRtlOrder = false
        )
        assertEquals("Segundo na esquerda", ltr[0].text)

        val rtl = com.example.ocr.ComicBubbleOcrProcessor.sortReadingOrder(
            listOf(leftBubble, rightBubble),
            mangaRtlOrder = true
        )
        assertEquals("Primeiro na direita", rtl[0].text)
    }

    @Test
    fun `onnx detector deduplicates nested text_bubble inside bubble and keeps distinct regions`() {
        val outerBubble = com.example.ocr.DetectedBubbleBox(
            rect = android.graphics.Rect(100, 100, 420, 340),
            labelId = com.example.ocr.DetectedBubbleBox.LABEL_BUBBLE,
            confidence = 0.92f
        )
        val innerText = com.example.ocr.DetectedBubbleBox(
            rect = android.graphics.Rect(130, 140, 390, 300),
            labelId = com.example.ocr.DetectedBubbleBox.LABEL_TEXT_BUBBLE,
            confidence = 0.89f
        )
        val freeNarration = com.example.ocr.DetectedBubbleBox(
            rect = android.graphics.Rect(120, 460, 540, 560),
            labelId = com.example.ocr.DetectedBubbleBox.LABEL_TEXT_FREE,
            confidence = 0.84f
        )

        val deduped = com.example.ocr.OnnxComicBubbleDetector.filterAndDeduplicateDetections(
            listOf(outerBubble, innerText, freeNarration)
        )
        assertEquals(2, deduped.size)
        assertTrue(deduped.any { it.isBubbleText })
        assertTrue(deduped.any { it.isFreeText })
        assertFalse(deduped.any { it.isBubbleContainer })
    }
}

