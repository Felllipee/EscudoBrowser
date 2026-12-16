package com.example.ocr

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.PixelCopy
import android.view.animation.DecelerateInterpolator
import android.webkit.WebView
import com.example.adblock.AdBlockEngine
import com.example.auth.findActivity
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import android.util.Log
import com.example.data.BrowserCacheManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

data class OcrTextSegment(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val originalText: String = text,
    val sourceLanguage: String = "pt",
    val writingStyle: String = "dialogue",
    val normalizedKey: String,
    val leftFraction: Float,
    val topFraction: Float,
    val rightFraction: Float,
    val bottomFraction: Float
)

data class ImageRectFraction(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class NexusOcrUiState(
    val isOnNexusToons: Boolean = false,
    val isReaderEnabled: Boolean = true,
    val isManualOverride: Boolean = false,
    val isOcrActive: Boolean = false,
    val isScanning: Boolean = false,
    val isNarrating: Boolean = false,
    val isTtsReady: Boolean = false,
    val isAiTranslateEnabled: Boolean = true,
    val segments: List<OcrTextSegment> = emptyList(),
    val activeSegmentIndex: Int = -1,
    val currentCaption: String = "",
    val activeOriginalText: String = "",
    val detectedLanguageLabel: String = "",
    val activeWritingStyleLabel: String = "",
    val statusMessage: String = "",
    val aiErrorMessage: String? = null,
    val showLiveOverlay: Boolean = true,
    val mangaRtlOrder: Boolean = false,
    val useOfflineNeuralVoice: Boolean = true,
    val isNeuralVoiceReady: Boolean = false,
    val isOnnxDetectorReady: Boolean = false
) {
    val isReaderAvailable: Boolean
        get() = isReaderEnabled || isOnNexusToons || isManualOverride
}

class NexusOcrNarrator(
    context: Context,
    private val scope: CoroutineScope
) : TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val onnxDetector = OnnxComicBubbleDetector(appContext)
    private val sherpaTts = SherpaNeuralTtsEngine(appContext, scope)
    private val geminiTranslator by lazy { GeminiComicVisionTranslator() }
    private val mainHandler = Handler(Looper.getMainLooper())

    private var tts: TextToSpeech? = null
    private var currentSpeechRate: Float = 1.0f
    private var autoScrollEnabled: Boolean = true
    private var aiTranslateEnabled: Boolean = true

    private val _state = MutableStateFlow(NexusOcrUiState())
    val state: StateFlow<NexusOcrUiState> = _state.asStateFlow()

    private val recentlySpokenKeys = ArrayDeque<String>()
    private val overlayExclusionWindowRects = java.util.concurrent.ConcurrentHashMap<String, Rect>()
    private val aiFrameCache = object : LinkedHashMap<Long, List<OcrTextSegment>>(12, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, List<OcrTextSegment>>?): Boolean {
            return size > 10
        }
    }
    private var scanJob: Job? = null
    private var followUpScanJob: Job? = null
    private var scrollAdvanceJob: Job? = null
    private var aiNoticeDismissJob: Job? = null
    private var attachedWebView: WebView? = null
    private var lastObservedUrl: String = ""
    private var isProgrammaticScroll = false
    private var activeUtteranceId: String? = null
    @Volatile
    private var aiDisabledForSessionDueToAuth = false

    init {
        try {
            tts = TextToSpeech(appContext, this)
        } catch (_: Exception) {
            _state.update { it.copy(isTtsReady = false) }
        }
        ensureLocalOcrModuleRequested()
        scope.launch(Dispatchers.IO) {
            val detectorOk = onnxDetector.warmUp()
            val neuralOk = sherpaTts.warmUp()
            _state.update {
                it.copy(
                    isOnnxDetectorReady = detectorOk,
                    isNeuralVoiceReady = neuralOk
                )
            }
        }
    }

    private fun ensureLocalOcrModuleRequested() {
        try {
            val moduleInstallClient = ModuleInstall.getClient(appContext)
            val request = ModuleInstallRequest.newBuilder()
                .addApi(recognizer)
                .build()
            moduleInstallClient.installModules(request)
                .addOnFailureListener { err ->
                    Log.w(TAG, "Optional ML Kit module install check: ${err.localizedMessage}")
                }
        } catch (e: Exception) {
            Log.w(TAG, "ModuleInstall unavailable in current environment", e)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val engine = tts ?: return
            val ptBr = Locale.forLanguageTag("pt-BR")
            val langResult = engine.isLanguageAvailable(ptBr)
            if (langResult >= TextToSpeech.LANG_AVAILABLE) {
                engine.language = ptBr
            } else {
                engine.language = Locale.getDefault()
            }
            engine.setSpeechRate(currentSpeechRate)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}

                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        if (utteranceId != null && utteranceId == activeUtteranceId) {
                            onSegmentFinishedSpeaking()
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        if (utteranceId != null && utteranceId == activeUtteranceId) {
                            onSegmentFinishedSpeaking()
                        }
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    mainHandler.post {
                        if (utteranceId != null && utteranceId == activeUtteranceId) {
                            onSegmentFinishedSpeaking()
                        }
                    }
                }
            })
            _state.update { it.copy(isTtsReady = true) }
        } else {
            _state.update {
                it.copy(
                    isTtsReady = false,
                    statusMessage = "Voz indisponível neste dispositivo"
                )
            }
        }
    }

    fun updateSettings(
        speechRate: Float,
        autoScroll: Boolean,
        aiTranslate: Boolean = aiTranslateEnabled
    ) {
        currentSpeechRate = speechRate.coerceIn(0.6f, 2.0f)
        autoScrollEnabled = autoScroll
        if (aiTranslate && !aiTranslateEnabled) {
            // User explicitly re-enabled AI translation: allow trying AI again
            aiDisabledForSessionDueToAuth = false
        }
        aiTranslateEnabled = aiTranslate
        tts?.setSpeechRate(currentSpeechRate)
        _state.update {
            it.copy(
                isAiTranslateEnabled = aiTranslate,
                aiErrorMessage = if (!aiTranslate) null else it.aiErrorMessage
            )
        }
    }

    fun dismissAiError() {
        aiNoticeDismissJob?.cancel()
        _state.update { it.copy(aiErrorMessage = null) }
    }

    fun updateOverlayExclusionRect(key: String, windowRect: Rect?) {
        if (windowRect == null || windowRect.width() <= 0 || windowRect.height() <= 0) {
            overlayExclusionWindowRects.remove(key)
        } else {
            overlayExclusionWindowRects[key] = Rect(windowRect)
        }
    }

    fun setReaderEnabled(enabled: Boolean, webView: WebView?) {
        attachedWebView = webView ?: attachedWebView
        if (!enabled) {
            stopNarration()
            recentlySpokenKeys.clear()
            _state.update {
                it.copy(
                    isReaderEnabled = false,
                    isManualOverride = false,
                    isOcrActive = false,
                    segments = emptyList(),
                    activeSegmentIndex = -1,
                    statusMessage = ""
                )
            }
            return
        }

        _state.update {
            it.copy(
                isReaderEnabled = true,
                isManualOverride = true,
                isOcrActive = true,
                statusMessage = if (it.isNarrating) it.statusMessage else "OCR pronto na tela"
            )
        }
        attachedWebView?.let { wv ->
            if (_state.value.isOnNexusToons || _state.value.isNarrating) {
                scheduleOcrScan(wv, delayMs = 150L, resumeNarrationIfPlaying = _state.value.isNarrating)
            }
        }
    }

    fun setManualOverride(enabled: Boolean, webView: WebView?) {
        setReaderEnabled(enabled, webView)
    }

    fun onActivePageChanged(url: String, webView: WebView?, title: String? = null) {
        if (webView != null) {
            attachedWebView = webView
        }
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank() || cleanUrl == "about:blank") return

        val onNexus = isNexusToonsUrl(cleanUrl, title)
        val sameUrl = cleanUrl == lastObservedUrl
        if (sameUrl) {
            if (onNexus && !_state.value.isOnNexusToons) {
                _state.update { it.copy(isOnNexusToons = true, isOcrActive = true) }
            }
            return
        }
        lastObservedUrl = cleanUrl

        val wasNarrating = _state.value.isNarrating
        if (wasNarrating) {
            sherpaTts.stop()
            tts?.stop()
            activeUtteranceId = null
        }

        _state.update {
            it.copy(
                isOnNexusToons = onNexus,
                isOcrActive = it.isReaderEnabled || onNexus || it.isManualOverride,
                isNarrating = wasNarrating,
                segments = emptyList(),
                activeSegmentIndex = -1,
                currentCaption = "",
                activeOriginalText = "",
                statusMessage = when {
                    wasNarrating -> "Lendo nova página..."
                    onNexus -> "OCR ativo na leitura"
                    else -> ""
                }
            )
        }
        val targetWv = webView ?: attachedWebView
        if (targetWv != null && (onNexus || wasNarrating)) {
            scheduleOcrScan(
                webView = targetWv,
                delayMs = 350L,
                resumeNarrationIfPlaying = wasNarrating,
                preferAiVision = wasNarrating && aiTranslateEnabled
            )
        }
    }

    fun onPageSettled(url: String, webView: WebView?, title: String? = null) {
        if (webView != null) {
            attachedWebView = webView
        }
        val onNexus = isNexusToonsUrl(url, title)
        if (webView == null || (!onNexus && !_state.value.isNarrating)) return
        scheduleOcrScan(
            webView = webView,
            delayMs = 380L,
            resumeNarrationIfPlaying = _state.value.isNarrating,
            preferAiVision = _state.value.isNarrating && aiTranslateEnabled
        )
        scheduleLazyImageFollowUp(webView)
    }

    fun onDomImagesUpdated(url: String, webView: WebView?) {
        if (webView != null) attachedWebView = webView
        val onNexus = isNexusToonsUrl(url)
        if (!onNexus && !_state.value.isNarrating) return
        val target = webView ?: attachedWebView ?: return
        if (!_state.value.isNarrating) {
            scheduleOcrScan(target, delayMs = 420L, resumeNarrationIfPlaying = false)
        }
    }

    fun rescanNow(webView: WebView?) {
        val target = webView ?: attachedWebView ?: return
        _state.update {
            it.copy(
                isOcrActive = true,
                aiErrorMessage = null,
                statusMessage = if (aiTranslateEnabled) {
                    "Analisando e traduzindo tela com IA..."
                } else {
                    "Escaneando tela..."
                }
            )
        }
        scheduleOcrScan(
            webView = target,
            delayMs = 50L,
            resumeNarrationIfPlaying = _state.value.isNarrating,
            allowReReadVisible = false,
            preferAiVision = aiTranslateEnabled
        )
    }

    fun onWebViewScrollEvent(url: String, webView: WebView?) {
        if (webView != null) attachedWebView = webView
        val available = _state.value.isReaderAvailable || isNexusToonsUrl(url)
        if (!available || webView == null) return
        if (isProgrammaticScroll) return

        // User manually moved the screen: keep narration synced with the new position!
        if (_state.value.isNarrating) {
            sherpaTts.stop()
            tts?.stop()
            activeUtteranceId = null
            _state.update {
                it.copy(
                    activeSegmentIndex = -1,
                    statusMessage = "Sincronizando com a tela..."
                )
            }
        }
        scheduleOcrScan(
            webView = webView,
            delayMs = 360L,
            resumeNarrationIfPlaying = _state.value.isNarrating,
            allowReReadVisible = true,
            preferAiVision = _state.value.isNarrating && aiTranslateEnabled
        )
    }

    fun toggleNarration(webView: WebView?) {
        attachedWebView = webView ?: attachedWebView
        if (_state.value.isNarrating) {
            stopNarration()
        } else {
            startNarration(attachedWebView)
        }
    }

    fun startNarration(webView: WebView?) {
        attachedWebView = webView ?: attachedWebView
        val targetWv = attachedWebView
        if (targetWv == null) {
            _state.update {
                it.copy(
                    isReaderEnabled = true,
                    isNarrating = false,
                    aiErrorMessage = "Aguardando a página terminar de carregar para ler a tela."
                )
            }
            return
        }
        recentlySpokenKeys.clear()
        aiNoticeDismissJob?.cancel()
        _state.update {
            it.copy(
                isReaderEnabled = true,
                isOcrActive = true,
                isNarrating = true,
                currentCaption = "",
                activeOriginalText = "",
                detectedLanguageLabel = "",
                activeWritingStyleLabel = "",
                aiErrorMessage = null,
                statusMessage = if (aiTranslateEnabled) {
                    "Lendo e traduzindo tela com IA..."
                } else {
                    "Lendo tela com OCR..."
                }
            )
        }
        scheduleOcrScan(
            webView = targetWv,
            delayMs = 80L,
            resumeNarrationIfPlaying = true,
            allowReReadVisible = true,
            preferAiVision = aiTranslateEnabled
        )
    }

    fun stopNarration() {
        scrollAdvanceJob?.cancel()
        aiNoticeDismissJob?.cancel()
        activeUtteranceId = null
        try {
            sherpaTts.stop()
            tts?.stop()
        } catch (_: Exception) {
        }
        _state.update {
            it.copy(
                isNarrating = false,
                activeSegmentIndex = -1,
                currentCaption = "",
                activeOriginalText = "",
                detectedLanguageLabel = "",
                activeWritingStyleLabel = "",
                aiErrorMessage = null,
                statusMessage = if (it.isReaderAvailable) "OCR pronto • Narração pausada" else ""
            )
        }
    }

    fun toggleLiveOverlay() {
        _state.update { it.copy(showLiveOverlay = !it.showLiveOverlay) }
    }

    fun toggleMangaRtlOrder() {
        _state.update { current ->
            val nextRtl = !current.mangaRtlOrder
            current.copy(
                mangaRtlOrder = nextRtl,
                segments = ComicBubbleOcrProcessor.sortReadingOrder(current.segments, nextRtl)
            )
        }
    }

    fun toggleNeuralVoice() {
        _state.update { current ->
            val next = !current.useOfflineNeuralVoice
            if (!next) {
                sherpaTts.stop()
            } else {
                tts?.stop()
            }
            current.copy(useOfflineNeuralVoice = next)
        }
    }

    private fun scheduleLazyImageFollowUp(webView: WebView) {
        followUpScanJob?.cancel()
        followUpScanJob = scope.launch {
            delay(1600L)
            if (_state.value.isReaderAvailable && _state.value.segments.isEmpty() && !_state.value.isScanning) {
                scheduleOcrScan(
                    webView = webView,
                    delayMs = 50L,
                    resumeNarrationIfPlaying = _state.value.isNarrating
                )
            }
        }
    }

    private fun scheduleOcrScan(
        webView: WebView,
        delayMs: Long,
        resumeNarrationIfPlaying: Boolean,
        allowReReadVisible: Boolean = false,
        preferAiVision: Boolean = false
    ) {
        scanJob?.cancel()
        scanJob = scope.launch {
            delay(delayMs)
            if (!_state.value.isReaderAvailable) return@launch
            _state.update { it.copy(isScanning = true) }

            val scrollCaps = queryScrollCapabilities(webView)
            val imageBounds = queryVisibleContentImageBounds(webView)
            val capture = captureWebViewViewport(webView)
            if (capture == null) {
                _state.update {
                    it.copy(
                        isScanning = false,
                        statusMessage = "Aguardando carregamento da página..."
                    )
                }
                return@launch
            }
            val bitmap = capture.bitmap
            val exclusionFractions = capture.exclusionFractions

            val useAiVision = preferAiVision &&
                aiTranslateEnabled &&
                !aiDisabledForSessionDueToAuth &&
                BrowserCacheManager.isNetworkAvailable(appContext)

            var aiFallbackNotice: String? = null
            var usedAiSuccessfully = false

            val rawSegments: List<OcrTextSegment> = try {
                if (useAiVision) {
                    try {
                        val frameHash = computeFrameHash(bitmap)
                        val cached = aiFrameCache[frameHash]
                        if (cached != null) {
                            usedAiSuccessfully = true
                            cached
                        } else {
                            val aiSegments = geminiTranslator.recognizeAndTranslate(
                                viewportBitmap = bitmap,
                                imageBounds = imageBounds,
                                exclusionRects = exclusionFractions
                            )
                            aiFrameCache[frameHash] = aiSegments
                            usedAiSuccessfully = true
                            aiSegments
                        }
                    } catch (e: TimeoutCancellationException) {
                        Log.e(TAG, "AI OCR translation timed out; falling back to local OCR", e)
                        aiFallbackNotice = "IA demorou • Lendo com OCR local"
                        recognizeSortedSegmentsLocalSafe(bitmap, imageBounds, exclusionFractions)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "AI OCR translation failed; falling back to local OCR", e)
                        val rawMsg = e.localizedMessage.orEmpty()
                        val lower = rawMsg.lowercase(Locale.ROOT)
                        if ("403" in lower || "app check" in lower || "attestation" in lower) {
                            if (!aiDisabledForSessionDueToAuth) {
                                aiFallbackNotice = "IA requer App Check oficial • Usando OCR local"
                            }
                            aiDisabledForSessionDueToAuth = true
                        } else {
                            val shortMsg = rawMsg.take(80).ifBlank { "indisponível" }
                            aiFallbackNotice = "IA falhou ($shortMsg) • Usando OCR local"
                        }
                        recognizeSortedSegmentsLocalSafe(bitmap, imageBounds, exclusionFractions)
                    }
                } else {
                    recognizeSortedSegmentsLocalSafe(bitmap, imageBounds, exclusionFractions)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "OCR processing failed", e)
                emptyList()
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }

            val segments = filterSegmentsForViewportAndChrome(
                segments = rawSegments,
                canScrollUp = scrollCaps.canScrollUp,
                canScrollDown = scrollCaps.canScrollDown && autoScrollEnabled,
                exclusionRects = exclusionFractions
            )

            if (allowReReadVisible && segments.isNotEmpty()) {
                val currentKeys = segments.map { it.normalizedKey }.toSet()
                recentlySpokenKeys.removeAll { spoken ->
                    spoken in currentKeys || isFuzzyKeyMatch(spoken, currentKeys)
                }
            }

            _state.update {
                it.copy(
                    isScanning = false,
                    segments = segments,
                    activeSegmentIndex = -1,
                    aiErrorMessage = aiFallbackNotice ?: if (usedAiSuccessfully) null else it.aiErrorMessage,
                    statusMessage = when {
                        it.isNarrating && segments.isNotEmpty() ->
                            if (usedAiSuccessfully) "Narrando em português (IA)..." else "Narrando conteúdo..."
                        it.isNarrating && segments.isEmpty() -> "Sem texto visível • Avançando..."
                        segments.isNotEmpty() -> "${segments.size} balões lidos na tela"
                        else -> "OCR ativo • Role para ler"
                    }
                )
            }

            if (aiFallbackNotice != null) {
                aiNoticeDismissJob?.cancel()
                aiNoticeDismissJob = scope.launch {
                    delay(4500L)
                    _state.update { it.copy(aiErrorMessage = null) }
                }
            }

            if (resumeNarrationIfPlaying && _state.value.isNarrating) {
                speakNextUnspokenOrScroll(webView)
            }
        }
    }

    private suspend fun recognizeSortedSegmentsLocalSafe(
        bitmap: Bitmap,
        imageBounds: List<ImageRectFraction>,
        exclusionRects: List<ImageRectFraction>
    ): List<OcrTextSegment> {
        return try {
            recognizeSortedSegmentsLocal(bitmap, imageBounds, exclusionRects)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Local ML Kit OCR failed", e)
            ensureLocalOcrModuleRequested()
            emptyList()
        }
    }

    private fun computeFrameHash(bitmap: Bitmap): Long {
        val thumb = Bitmap.createScaledBitmap(bitmap, 24, 24, false)
        var hash = 1125899906842597L
        try {
            val pixels = IntArray(24 * 24)
            thumb.getPixels(pixels, 0, 24, 0, 0, 24, 24)
            for (px in pixels) {
                hash = 31L * hash + px.toLong()
            }
        } finally {
            if (thumb !== bitmap && !thumb.isRecycled) {
                thumb.recycle()
            }
        }
        return hash
    }

    private fun speakNextUnspokenOrScroll(webView: WebView?) {
        val currentState = _state.value
        if (!currentState.isNarrating) return

        val nextIdx = currentState.segments.indexOfFirst { seg ->
            !wasKeyRecentlySpoken(seg.normalizedKey, recentlySpokenKeys)
        }

        if (nextIdx >= 0) {
            val segment = currentState.segments[nextIdx]
            rememberSpokenKey(segment.normalizedKey)
            val langBadge = GeminiComicVisionTranslator.formatLanguageBadge(segment.sourceLanguage)
            val styleLabel = GeminiComicVisionTranslator.formatStyleLabel(segment.writingStyle)
            _state.update {
                it.copy(
                    activeSegmentIndex = nextIdx,
                    currentCaption = segment.text,
                    activeOriginalText = if (segment.originalText != segment.text) segment.originalText else "",
                    detectedLanguageLabel = langBadge,
                    activeWritingStyleLabel = styleLabel,
                    statusMessage = "Narrando (${nextIdx + 1}/${currentState.segments.size})"
                )
            }
            if (_state.value.useOfflineNeuralVoice && sherpaTts.isReady) {
                val upcoming = currentState.segments
                    .drop(nextIdx + 1)
                    .firstOrNull { !wasKeyRecentlySpoken(it.normalizedKey, recentlySpokenKeys) }
                if (upcoming != null) {
                    sherpaTts.prefetch(upcoming.text, currentSpeechRate)
                }
            }
            speakSegment(segment)
        } else {
            advanceScreenAndContinue(webView)
        }
    }

    private fun onSegmentFinishedSpeaking() {
        if (!_state.value.isNarrating) return
        speakNextUnspokenOrScroll(attachedWebView)
    }

    private fun speakSegment(segment: OcrTextSegment) {
        if (_state.value.useOfflineNeuralVoice && sherpaTts.isReady) {
            activeUtteranceId = null
            val started = sherpaTts.speak(segment.text, currentSpeechRate) {
                onSegmentFinishedSpeaking()
            }
            if (started) return
        }

        val engine = tts
        val utteranceId = UUID.randomUUID().toString()
        val queued = if (engine != null && _state.value.isTtsReady) {
            try {
                activeUtteranceId = utteranceId
                engine.setSpeechRate(currentSpeechRate)
                engine.speak(segment.text, TextToSpeech.QUEUE_FLUSH, null, utteranceId) == TextToSpeech.SUCCESS
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
        if (!queued) {
            activeUtteranceId = null
            // Fallback simulated pacing if TTS engine isn't ready or failed to queue
            scrollAdvanceJob?.cancel()
            scrollAdvanceJob = scope.launch {
                delay((segment.text.length * 45L).coerceIn(1100L, 4500L))
                onSegmentFinishedSpeaking()
            }
        }
    }

    private fun advanceScreenAndContinue(webView: WebView?) {
        val target = webView ?: attachedWebView
        if (target == null || !autoScrollEnabled) {
            _state.update {
                it.copy(
                    isNarrating = false,
                    activeSegmentIndex = -1,
                    currentCaption = "",
                    activeOriginalText = "",
                    detectedLanguageLabel = "",
                    activeWritingStyleLabel = "",
                    statusMessage = "Leitura da tela concluída"
                )
            }
            return
        }

        scrollAdvanceJob?.cancel()
        scrollAdvanceJob = scope.launch {
            val stepPx = withContext(Dispatchers.Main) {
                (target.height * 0.48f).toInt().coerceAtLeast(260)
            }
            val nativeCanScroll = withContext(Dispatchers.Main) {
                target.canScrollVertically(1)
            }

            if (nativeCanScroll) {
                _state.update {
                    it.copy(
                        activeSegmentIndex = -1,
                        currentCaption = "",
                        activeOriginalText = "",
                        detectedLanguageLabel = "",
                        activeWritingStyleLabel = "",
                        aiErrorMessage = null,
                        statusMessage = "Rolando tela para continuar..."
                    )
                }
                withContext(Dispatchers.Main) {
                    isProgrammaticScroll = true
                    val startY = target.scrollY
                    val animator = ObjectAnimator.ofInt(target, "scrollY", startY, startY + stepPx)
                    animator.duration = 460L
                    animator.interpolator = DecelerateInterpolator()
                    animator.start()
                }
                delay(760L)
                withContext(Dispatchers.Main) {
                    isProgrammaticScroll = false
                }
            } else {
                // Fallback for SPA readers that scroll inside a nested overflow container
                _state.update {
                    it.copy(
                        activeSegmentIndex = -1,
                        currentCaption = "",
                        activeOriginalText = "",
                        detectedLanguageLabel = "",
                        activeWritingStyleLabel = "",
                        aiErrorMessage = null,
                        statusMessage = "Rolando leitor..."
                    )
                }
                val scrolledInDom = scrollDomContainer(target, (stepPx * 0.85f).toInt().coerceAtLeast(220))
                if (!scrolledInDom) {
                    _state.update {
                        it.copy(
                            isNarrating = false,
                            activeSegmentIndex = -1,
                            currentCaption = "",
                            activeOriginalText = "",
                            detectedLanguageLabel = "",
                            activeWritingStyleLabel = "",
                            statusMessage = "Fim do capítulo alcançado"
                        )
                    }
                    return@launch
                }
                delay(620L)
            }

            if (_state.value.isNarrating) {
                scheduleOcrScan(
                    webView = target,
                    delayMs = 100L,
                    resumeNarrationIfPlaying = true,
                    allowReReadVisible = false,
                    preferAiVision = aiTranslateEnabled
                )
            }
        }
    }

    private suspend fun scrollDomContainer(webView: WebView, cssPx: Int): Boolean =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val js = """
                    (function() {
                      var se = document.scrollingElement || document.documentElement || document.body;
                      if (se && (se.scrollHeight - se.clientHeight - se.scrollTop) > 20) {
                        se.scrollBy({ top: $cssPx, behavior: 'smooth' });
                        return 'scrolled';
                      }
                      var candidates = document.querySelectorAll('main, div, section');
                      for (var i = 0; i < candidates.length; i++) {
                        var el = candidates[i];
                        if (el.clientHeight > 250 && (el.scrollHeight - el.clientHeight - el.scrollTop) > 20) {
                          var st = getComputedStyle(el).overflowY;
                          if (st === 'auto' || st === 'scroll') {
                            el.scrollBy({ top: $cssPx, behavior: 'smooth' });
                            return 'scrolled';
                          }
                        }
                      }
                      return 'end';
                    })();
                """.trimIndent()
                try {
                    isProgrammaticScroll = true
                    webView.evaluateJavascript(js) { res ->
                        mainHandler.postDelayed({ isProgrammaticScroll = false }, 950L)
                        if (cont.isActive) {
                            cont.resume(res?.contains("scrolled") == true)
                        }
                    }
                } catch (_: Exception) {
                    isProgrammaticScroll = false
                    if (cont.isActive) cont.resume(false)
                }
            }
        }

    private fun rememberSpokenKey(key: String) {
        recentlySpokenKeys.addLast(key)
        while (recentlySpokenKeys.size > 28) {
            recentlySpokenKeys.removeFirst()
        }
    }

    private suspend fun queryVisibleContentImageBounds(webView: WebView): List<ImageRectFraction> =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val js = """
                    (function() {
                      var vw = window.innerWidth || 1, vh = window.innerHeight || 1;
                      var nodes = document.querySelectorAll('img, canvas, svg');
                      var out = [];
                      for (var i = 0; i < nodes.length; i++) {
                        var el = nodes[i];
                        if (el.closest && el.closest('header, nav, footer, button, [role="button"]')) continue;
                        var r = el.getBoundingClientRect();
                        if (r.width >= vw * 0.45 && r.height >= 160 && r.bottom > 0 && r.top < vh) {
                          out.push([
                            Math.max(0, r.left / vw),
                            Math.max(0, r.top / vh),
                            Math.min(1, r.right / vw),
                            Math.min(1, r.bottom / vh)
                          ]);
                        }
                      }
                      return JSON.stringify(out);
                    })();
                """.trimIndent()
                try {
                    webView.evaluateJavascript(js) { raw ->
                        val parsed = parseImageBoundsJson(raw)
                        if (cont.isActive) cont.resume(parsed)
                    }
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(emptyList())
                }
            }
        }

    private data class ScrollCapabilities(
        val canScrollUp: Boolean,
        val canScrollDown: Boolean
    )

    private data class ViewportCapture(
        val bitmap: Bitmap,
        val exclusionFractions: List<ImageRectFraction>
    )

    private suspend fun queryScrollCapabilities(webView: WebView): ScrollCapabilities =
        withContext(Dispatchers.Main) {
            val nativeUp = webView.canScrollVertically(-1)
            val nativeDown = webView.canScrollVertically(1)
            if (nativeUp && nativeDown) {
                return@withContext ScrollCapabilities(canScrollUp = true, canScrollDown = true)
            }
            suspendCancellableCoroutine { cont ->
                val js = """
                    (function() {
                      var up = false, down = false;
                      var se = document.scrollingElement || document.documentElement || document.body;
                      if (se) {
                        if (se.scrollTop > 20) up = true;
                        if ((se.scrollHeight - se.clientHeight - se.scrollTop) > 20) down = true;
                      }
                      if (!up || !down) {
                        var candidates = document.querySelectorAll('main, div, section');
                        for (var i = 0; i < candidates.length; i++) {
                          var el = candidates[i];
                          if (el.clientHeight > 250) {
                            var st = getComputedStyle(el).overflowY;
                            if (st === 'auto' || st === 'scroll') {
                              if (el.scrollTop > 20) up = true;
                              if ((el.scrollHeight - el.clientHeight - el.scrollTop) > 20) down = true;
                            }
                          }
                        }
                      }
                      return (up ? '1' : '0') + ',' + (down ? '1' : '0');
                    })();
                """.trimIndent()
                try {
                    webView.evaluateJavascript(js) { raw ->
                        val parts = raw?.trim()?.removeSurrounding("\"")?.split(",")
                        val domUp = parts?.getOrNull(0) == "1"
                        val domDown = parts?.getOrNull(1) == "1"
                        if (cont.isActive) {
                            cont.resume(
                                ScrollCapabilities(
                                    canScrollUp = nativeUp || domUp,
                                    canScrollDown = nativeDown || domDown
                                )
                            )
                        }
                    }
                } catch (_: Exception) {
                    if (cont.isActive) {
                        cont.resume(ScrollCapabilities(canScrollUp = nativeUp, canScrollDown = nativeDown))
                    }
                }
            }
        }

    private suspend fun captureWebViewViewport(webView: WebView): ViewportCapture? =
        withContext(Dispatchers.Main) {
            val width = webView.width
            val height = webView.height
            if (width <= 20 || height <= 20 || !webView.isAttachedToWindow) return@withContext null

            val webViewLoc = IntArray(2)
            webView.getLocationInWindow(webViewLoc)

            val rawBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val window = webView.context.findActivity()?.window
                if (window != null) {
                    captureWithPixelCopy(window, webView, width, height)
                        ?: captureWithCanvas(webView, width, height)
                } else {
                    captureWithCanvas(webView, width, height)
                }
            } else {
                captureWithCanvas(webView, width, height)
            } ?: return@withContext null

            // Keep higher resolution (up to 1440px) so smaller comic bubble fonts remain sharp
            val sized = if (rawBitmap.width > 1440) {
                val ratio = 1440f / rawBitmap.width.toFloat()
                val targetH = (rawBitmap.height * ratio).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(rawBitmap, 1440, targetH, true)
                if (scaled !== rawBitmap) {
                    rawBitmap.recycle()
                }
                scaled
            } else {
                rawBitmap
            }

            val exclusionFractions = computeOverlayExclusionFractions(
                webViewLocX = webViewLoc[0],
                webViewLocY = webViewLoc[1],
                webViewWidth = width,
                webViewHeight = height
            )

            // Mask every visible app overlay bar/pill/button so OCR never reads tool UI chrome
            maskAppOverlayCorners(sized, exclusionFractions)
            ViewportCapture(bitmap = sized, exclusionFractions = exclusionFractions)
        }

    private fun computeOverlayExclusionFractions(
        webViewLocX: Int,
        webViewLocY: Int,
        webViewWidth: Int,
        webViewHeight: Int
    ): List<ImageRectFraction> {
        val w = webViewWidth.toFloat().coerceAtLeast(1f)
        val h = webViewHeight.toFloat().coerceAtLeast(1f)
        val out = mutableListOf<ImageRectFraction>()

        // Static corner safeguards for floating top-right mic & bottom-right shield dot
        out.add(ImageRectFraction(0.84f, 0f, 1f, 0.12f))
        out.add(ImageRectFraction(0.82f, 0.89f, 1f, 1f))

        // Measured live Compose overlays (bottom-left caption/error pills, options menu, toolbars)
        for (winRect in overlayExclusionWindowRects.values) {
            val left = ((winRect.left - webViewLocX) / w - 0.01f).coerceIn(0f, 1f)
            val top = ((winRect.top - webViewLocY) / h - 0.01f).coerceIn(0f, 1f)
            val right = ((winRect.right - webViewLocX) / w + 0.01f).coerceIn(0f, 1f)
            val bottom = ((winRect.bottom - webViewLocY) / h + 0.01f).coerceIn(0f, 1f)
            if (right > left && bottom > top) {
                out.add(ImageRectFraction(left, top, right, bottom))
            }
        }
        return out
    }

    private fun maskAppOverlayCorners(
        bitmap: Bitmap,
        exclusionFractions: List<ImageRectFraction>
    ) {
        try {
            val canvas = Canvas(bitmap)
            val paint = android.graphics.Paint().apply {
                color = android.graphics.Color.WHITE
                style = android.graphics.Paint.Style.FILL
            }
            val w = bitmap.width.toFloat()
            val h = bitmap.height.toFloat()
            for (rect in exclusionFractions) {
                canvas.drawRect(
                    rect.left * w,
                    rect.top * h,
                    rect.right * w,
                    rect.bottom * h,
                    paint
                )
            }
        } catch (_: Exception) {
        }
    }

    private suspend fun captureWithPixelCopy(
        window: android.view.Window,
        webView: WebView,
        width: Int,
        height: Int
    ): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val loc = IntArray(2)
        webView.getLocationInWindow(loc)
        val decor = window.decorView
        val left = loc[0].coerceIn(0, (decor.width - 1).coerceAtLeast(0))
        val top = loc[1].coerceIn(0, (decor.height - 1).coerceAtLeast(0))
        val right = (loc[0] + width).coerceIn(left + 1, decor.width.coerceAtLeast(left + 1))
        val bottom = (loc[1] + height).coerceIn(top + 1, decor.height.coerceAtLeast(top + 1))
        val rect = Rect(left, top, right, bottom)
        if (rect.width() <= 1 || rect.height() <= 1) return null

        val bitmap = try {
            Bitmap.createBitmap(rect.width(), rect.height(), Bitmap.Config.ARGB_8888)
        } catch (_: OutOfMemoryError) {
            return null
        }

        return suspendCancellableCoroutine { cont ->
            try {
                PixelCopy.request(
                    window,
                    rect,
                    bitmap,
                    { copyResult ->
                        if (cont.isActive) {
                            if (copyResult == PixelCopy.SUCCESS) {
                                cont.resume(bitmap)
                            } else {
                                bitmap.recycle()
                                cont.resume(null)
                            }
                        } else {
                            bitmap.recycle()
                        }
                    },
                    mainHandler
                )
            } catch (_: Exception) {
                bitmap.recycle()
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private fun captureWithCanvas(webView: WebView, width: Int, height: Int): Bitmap? {
        return try {
            val scale = (900f / width.toFloat()).coerceAtMost(1f)
            val bmpW = (width * scale).toInt().coerceAtLeast(1)
            val bmpH = (height * scale).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            webView.draw(canvas)
            bitmap
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun recognizeSortedSegmentsLocal(
        bitmap: Bitmap,
        imageBounds: List<ImageRectFraction>,
        exclusionRects: List<ImageRectFraction>
    ): List<OcrTextSegment> =
        withContext(Dispatchers.Default) {
            ComicBubbleOcrProcessor.recognizeByBubble(
                bitmap = bitmap,
                recognizer = recognizer,
                imageBounds = imageBounds,
                exclusionRects = exclusionRects,
                mangaRtlOrder = _state.value.mangaRtlOrder,
                onnxDetector = onnxDetector
            )
        }

    fun release() {
        scanJob?.cancel()
        followUpScanJob?.cancel()
        scrollAdvanceJob?.cancel()
        aiNoticeDismissJob?.cancel()
        try {
            sherpaTts.release()
        } catch (_: Exception) {
        }
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        try {
            onnxDetector.close()
        } catch (_: Exception) {
        }
        try {
            recognizer.close()
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val TAG = "NexusOcrNarrator"

        fun isNexusToonsUrl(url: String?, title: String? = null): Boolean {
            val host = AdBlockEngine.extractHost(url)
            val hostMatch = host.contains("nexustoon") ||
                host.contains("nexus-toon") ||
                host.contains("nexusmanga") ||
                host.contains("nexusscan") ||
                host.contains("crystalcomic") ||
                host.contains("rystalcomic") ||
                host.contains("mangalivre") ||
                host.contains("lermanga") ||
                host.contains("slimeread") ||
                host.contains("webtoons") ||
                host.contains("toon") ||
                host.contains("manga") ||
                host.contains("manhwa")
            if (hostMatch) return true
            val t = title.orEmpty().lowercase(Locale.ROOT)
            return t.contains("nexustoon") ||
                t.contains("nexus toon") ||
                t.contains("nexus manga") ||
                t.contains("crystal comics") ||
                t.contains("rystalcomics")
        }

        fun parseImageBoundsJson(raw: String?): List<ImageRectFraction> {
            if (raw.isNullOrBlank() || raw == "null") return emptyList()
            val cleaned = raw.trim().removeSurrounding("\"").replace("\\\"", "\"")
            return try {
                val arr = org.json.JSONArray(cleaned)
                buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONArray(i) ?: continue
                        if (item.length() == 4) {
                            add(
                                ImageRectFraction(
                                    left = item.optDouble(0, 0.0).toFloat().coerceIn(0f, 1f),
                                    top = item.optDouble(1, 0.0).toFloat().coerceIn(0f, 1f),
                                    right = item.optDouble(2, 1.0).toFloat().coerceIn(0f, 1f),
                                    bottom = item.optDouble(3, 1.0).toFloat().coerceIn(0f, 1f)
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun isCenterInsideAnyImageBox(
            centerX: Float,
            centerY: Float,
            boxes: List<ImageRectFraction>
        ): Boolean {
            return boxes.any { box ->
                centerX in box.left..box.right && centerY in box.top..box.bottom
            }
        }

        fun isBoxInsideOrNearAnyImage(
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            boxes: List<ImageRectFraction>
        ): Boolean {
            val marginX = 0.04f
            val marginY = 0.03f
            return boxes.any { box ->
                val exLeft = (box.left - marginX).coerceAtLeast(0f)
                val exTop = (box.top - marginY).coerceAtLeast(0f)
                val exRight = (box.right + marginX).coerceAtMost(1f)
                val exBottom = (box.bottom + marginY).coerceAtMost(1f)
                right >= exLeft && left <= exRight && bottom >= exTop && top <= exBottom
            }
        }

        private val ignoredWatermarkPatterns = listOf(
            Regex("""c?ry[s5]?t[a4][li1]?\s*c[o0](?:m|rn)[i1l]c[s5]?(?:\s*[.,]\s*c[o0](?:m|rn))?""", RegexOption.IGNORE_CASE),
            Regex("""(?:https?://)?(?:www\.)?(?:c?ry[s5]?t[a4][li1]?c[o0](?:m|rn)[i1l]c[s5]?|nexustoons?|nexusmangas)\s*[.,]\s*[a-z]{2,}""", RegexOption.IGNORE_CASE),
            Regex("""\bc?ry[s5]?t[a4][li1]?\b""", RegexOption.IGNORE_CASE),
            Regex("""(?:guerra\s+)?(?:contra\s+)?todos\s+[o0]s\s+br?ux[a4o0]s?""", RegexOption.IGNORE_CASE),
            Regex("""\bguerra\s+contra\s+todos\b""", RegexOption.IGNORE_CASE),
            Regex("""\b[o0]s\s+br?ux[a4o0]s?\b""", RegexOption.IGNORE_CASE)
        )

        private val appUiChromePhrases = listOf(
            "ia requer app check",
            "usando ocr local",
            "ia falhou",
            "ia demorou",
            "ocr ativo",
            "ocr pronto",
            "narracao pausada",
            "narração pausada",
            "narracao das imagens",
            "narração das imagens",
            "rolar tela automatico",
            "rolar tela automático",
            "destacar balao lido",
            "destacar balão lido",
            "escudoweb",
            "en → pt",
            "ja → pt",
            "ko → pt",
            "zh → pt",
            "ia → pt"
        )

        private fun normalizeConfusables(raw: String): String {
            val decomposed = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFD)
            val withoutDiacritics = decomposed.replace(Regex("\\p{Mn}+"), "")
            return withoutDiacritics
                .lowercase(Locale.ROOT)
                .replace('0', 'o')
                .replace('1', 'i')
                .replace('4', 'a')
                .replace('5', 's')
                .replace('$', 's')
                .replace('@', 'a')
                .replace("rn", "m")
        }

        fun shouldIgnoreWatermarkOrCredit(text: String): Boolean {
            val cleaned = cleanOcrText(text)
            if (cleaned.isBlank()) return true
            val normalized = normalizeConfusables(cleaned)
            if (ignoredWatermarkPatterns.any { it.containsMatchIn(normalized) }) {
                return true
            }
            val compact = normalized.replace(Regex("[^a-z0-9]"), "")
            return compact.contains("rystalcomic") ||
                compact.contains("crystalcomic") ||
                compact.contains("crytalcomic") ||
                compact.contains("rytalcomic") ||
                compact.contains("rystalcom") ||
                compact.contains("crystalcom") ||
                compact.contains("crytal") ||
                compact.contains("rystal") ||
                compact.contains("guerracontratodososbuxa") ||
                compact.contains("guerracontratodososbruxa") ||
                compact.contains("contratodososbuxa") ||
                compact.contains("contratodososbruxa") ||
                compact.contains("todososbuxa") ||
                compact.contains("todososbruxa") ||
                compact.contains("guerracontratodos") ||
                compact == "osbuxas" ||
                compact == "osbruxas"
        }

        fun isAppUiChromeText(text: String): Boolean {
            val norm = normalizeConfusables(cleanOcrText(text))
            if (norm.isBlank()) return true
            return appUiChromePhrases.any { phrase ->
                norm.contains(normalizeConfusables(phrase))
            }
        }

        fun stripIgnoredWatermarks(lines: List<String>): String {
            val perLineStripped = lines
                .mapNotNull { line ->
                    var cleanedLine = line
                    for (pattern in ignoredWatermarkPatterns) {
                        cleanedLine = pattern.replace(cleanedLine, " ")
                    }
                    val trimmed = cleanedLine.trim()
                    if (trimmed.isBlank() || shouldIgnoreWatermarkOrCredit(trimmed)) null else trimmed
                }
                .joinToString("\n")

            if (perLineStripped.isBlank()) return ""
            // Also evaluate combined lines in case watermark wrapped across lines
            var joinedCheck = perLineStripped
            for (pattern in ignoredWatermarkPatterns) {
                joinedCheck = pattern.replace(joinedCheck, " ")
            }
            val cleanedJoined = cleanOcrText(joinedCheck)
            return if (shouldIgnoreWatermarkOrCredit(cleanedJoined)) "" else cleanedJoined
        }

        fun isBoxOverlappingAnyExclusion(
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            exclusions: List<ImageRectFraction>
        ): Boolean {
            if (exclusions.isEmpty()) return false
            val boxArea = ((right - left) * (bottom - top)).coerceAtLeast(0.0001f)
            return exclusions.any { ex ->
                val interLeft = maxOf(left, ex.left)
                val interTop = maxOf(top, ex.top)
                val interRight = minOf(right, ex.right)
                val interBottom = minOf(bottom, ex.bottom)
                if (interRight <= interLeft || interBottom <= interTop) {
                    false
                } else {
                    val interArea = (interRight - interLeft) * (interBottom - interTop)
                    (interArea / boxArea) >= 0.25f
                }
            }
        }

        fun filterSegmentsForViewportAndChrome(
            segments: List<OcrTextSegment>,
            canScrollUp: Boolean,
            canScrollDown: Boolean,
            exclusionRects: List<ImageRectFraction>
        ): List<OcrTextSegment> {
            return segments.filter { seg ->
                if (shouldIgnoreWatermarkOrCredit(seg.text) ||
                    shouldIgnoreWatermarkOrCredit(seg.originalText) ||
                    isAppUiChromeText(seg.text) ||
                    isAppUiChromeText(seg.originalText)
                ) {
                    return@filter false
                }
                if (isBoxOverlappingAnyExclusion(
                        seg.leftFraction,
                        seg.topFraction,
                        seg.rightFraction,
                        seg.bottomFraction,
                        exclusionRects
                    )
                ) {
                    return@filter false
                }
                val height = seg.bottomFraction - seg.topFraction
                // Skip thin clipped slivers at the top edge when scrolled down from prior screen
                if (canScrollUp && seg.topFraction <= 0.015f && height < 0.060f) {
                    return@filter false
                }
                // Defer bubbles cut off by the bottom screen edge until the next scroll step
                if (canScrollDown && seg.bottomFraction >= 0.945f && seg.topFraction > 0.72f) {
                    return@filter false
                }
                true
            }
        }

        fun mergeAdjacentBubbleSegments(segments: List<OcrTextSegment>): List<OcrTextSegment> {
            if (segments.size <= 1) return segments
            val ordered = segments.sortedWith(
                compareBy<OcrTextSegment>({ it.topFraction }, { it.leftFraction })
            )
            val merged = mutableListOf<OcrTextSegment>()
            for (seg in ordered) {
                val matchIdx = merged.indexOfLast { prev ->
                    val verticalGap = seg.topFraction - prev.bottomFraction
                    val horizontalOverlap = minOf(prev.rightFraction, seg.rightFraction) -
                        maxOf(prev.leftFraction, seg.leftFraction)
                    val prevCenterX = (prev.leftFraction + prev.rightFraction) * 0.5f
                    val segCenterX = (seg.leftFraction + seg.rightFraction) * 0.5f
                    val combinedWidth = maxOf(prev.rightFraction, seg.rightFraction) -
                        minOf(prev.leftFraction, seg.leftFraction)
                    verticalGap in -0.02f..0.030f &&
                        (horizontalOverlap > -0.02f || kotlin.math.abs(prevCenterX - segCenterX) <= 0.10f) &&
                        combinedWidth <= 0.68f &&
                        prev.sourceLanguage == seg.sourceLanguage
                }
                if (matchIdx >= 0) {
                    val prev = merged[matchIdx]
                    val combinedText = cleanOcrText("${prev.text} ${seg.text}")
                    val combinedOrig = cleanOcrText("${prev.originalText} ${seg.originalText}")
                    merged[matchIdx] = prev.copy(
                        text = combinedText,
                        originalText = combinedOrig,
                        normalizedKey = normalizeDedupeKey(combinedOrig.ifBlank { combinedText }),
                        leftFraction = minOf(prev.leftFraction, seg.leftFraction),
                        topFraction = minOf(prev.topFraction, seg.topFraction),
                        rightFraction = maxOf(prev.rightFraction, seg.rightFraction),
                        bottomFraction = maxOf(prev.bottomFraction, seg.bottomFraction)
                    )
                } else {
                    merged.add(seg)
                }
            }
            return merged
        }

        fun wasKeyRecentlySpoken(key: String, recentKeys: Collection<String>): Boolean {
            if (key.isBlank()) return true
            if (key in recentKeys) return true
            return isFuzzyKeyMatch(key, recentKeys)
        }

        private fun isFuzzyKeyMatch(key: String, recentKeys: Collection<String>): Boolean {
            if (key.length < 10) return false
            return recentKeys.any { prev ->
                if (prev.length < 10) return@any false
                val shorterLen = minOf(key.length, prev.length)
                val longerLen = maxOf(key.length, prev.length)
                (shorterLen.toFloat() / longerLen.toFloat()) >= 0.72f &&
                    (prev.contains(key) || key.contains(prev))
            }
        }

        fun cleanOcrText(raw: String): String {
            return raw
                .replace(Regex("-\\s*\\n\\s*"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        fun normalizeDedupeKey(text: String): String {
            return text.lowercase(Locale.ROOT)
                .replace(Regex("[^\\p{L}\\p{N}]"), "")
        }

        fun isReadableDialogue(text: String): Boolean {
            val trimmed = text.trim()
            if (trimmed.length < 2) return false
            val letters = trimmed.count { it.isLetter() }
            if (letters < 2) return false
            // Filter stray 2-letter consonant artifacts (e.g. "ll", "cs") without punctuation
            if (letters == 2 && trimmed.length <= 3) {
                val hasPunct = trimmed.any { it == '!' || it == '?' }
                val hasVowelOrCjk = trimmed.any { ch ->
                    val lower = ch.lowercaseChar()
                    lower in "aeiouáéíóúâêôãõàü" || ch.code >= 0x3040
                }
                if (!hasPunct && !hasVowelOrCjk) return false
            }
            return true
        }
    }
}
