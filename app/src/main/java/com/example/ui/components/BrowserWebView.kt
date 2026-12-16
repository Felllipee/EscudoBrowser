package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Message
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import com.example.adblock.AdBlockEngine
import com.example.adblock.AdBlockScripts
import com.example.data.BrowserCacheManager
import com.example.data.BrowserSettings
import com.example.ui.BrowserTab
import com.example.ui.BrowserViewModel
import kotlin.math.abs

private const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

private class EscudoJsBridge(
    private val onZapped: (String) -> Unit,
    private val onReaderScrolled: () -> Unit,
    private val onReaderImagesLoaded: () -> Unit
) {
    @JavascriptInterface
    fun onElementZapped(selector: String) {
        if (selector.isNotBlank()) {
            onZapped(selector)
        }
    }

    @JavascriptInterface
    fun onReaderScroll() {
        onReaderScrolled()
    }

    @JavascriptInterface
    fun onReaderImagesUpdated() {
        onReaderImagesLoaded()
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserWebView(
    tabs: List<BrowserTab>,
    activeTabId: String?,
    closedTabIds: Set<String>,
    isZapperModeActive: Boolean,
    isOcrReaderActive: Boolean,
    settings: BrowserSettings,
    viewModel: BrowserViewModel,
    onActiveWebViewChanged: (WebView?) -> Unit,
    onCustomVideoFullscreenChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestSettings by rememberUpdatedState(settings)
    val latestActiveTabId by rememberUpdatedState(activeTabId)
    val latestOcrReaderActive by rememberUpdatedState(isOcrReaderActive)
    val tabWebViews = remember { mutableStateMapOf<String, WebView>() }
    val loadedTargetUrls = remember { mutableMapOf<String, String>() }
    var hostContainer by remember { mutableStateOf<FrameLayout?>(null) }
    var customVideoView by remember { mutableStateOf<View?>(null) }
    var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var lastDesktopMode by remember { mutableStateOf(settings.desktopMode) }
    var lastIncognitoMode by remember { mutableStateOf(settings.isIncognitoEnabled) }
    var lastSmartCacheMode by remember { mutableStateOf(settings.smartCacheEnabled) }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                FrameLayout(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    hostContainer = this
                }
            },
            update = { container ->
                // Clean up closed tabs
                if (closedTabIds.isNotEmpty()) {
                    closedTabIds.forEach { closedId ->
                        tabWebViews.remove(closedId)?.let { oldWebView ->
                            container.removeView(oldWebView)
                            oldWebView.stopLoading()
                            oldWebView.destroy()
                        }
                        loadedTargetUrls.remove(closedId)
                        viewModel.acknowledgeClosedTab(closedId)
                    }
                }

                val activeTab = tabs.find { it.id == activeTabId }

                // Reconfigure all tabs if desktop mode, incognito, or smart cache toggled
                val configChanged = lastDesktopMode != settings.desktopMode ||
                    lastIncognitoMode != settings.isIncognitoEnabled ||
                    lastSmartCacheMode != settings.smartCacheEnabled
                if (configChanged) {
                    val incognitoTurnedOn = !lastIncognitoMode && settings.isIncognitoEnabled
                    val reloadNeeded = lastDesktopMode != settings.desktopMode ||
                        lastIncognitoMode != settings.isIncognitoEnabled
                    lastDesktopMode = settings.desktopMode
                    lastIncognitoMode = settings.isIncognitoEnabled
                    lastSmartCacheMode = settings.smartCacheEnabled
                    tabWebViews.values.forEach { wv ->
                        configureWebSettings(
                            wv,
                            settings.desktopMode,
                            settings.isIncognitoEnabled,
                            settings.smartCacheEnabled
                        )
                        if (incognitoTurnedOn) {
                            clearIncognitoData(wv)
                        }
                        if (reloadNeeded) {
                            wv.reload()
                        }
                    }
                }

                // Ensure WebView exists for active tab
                if (activeTab != null) {
                    val webView = tabWebViews.getOrPut(activeTab.id) {
                        createTabWebView(
                            context = container.context,
                            tabId = activeTab.id,
                            latestSettingsProvider = { latestSettings },
                            isOcrReaderActiveProvider = { latestOcrReaderActive },
                            viewModel = viewModel,
                            onShowCustomView = { view, callback ->
                                if (customVideoView != null) {
                                    callback?.onCustomViewHidden()
                                } else {
                                    customVideoView = view
                                    customViewCallback = callback
                                    onCustomVideoFullscreenChanged(true)
                                }
                            },
                            onHideCustomView = {
                                customVideoView = null
                                customViewCallback?.onCustomViewHidden()
                                customViewCallback = null
                                onCustomVideoFullscreenChanged(false)
                            }
                        ).also { newWebView ->
                            container.addView(
                                newWebView,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                        }
                    }

                    // Show only active tab's WebView so background tabs keep scroll & playback state
                    tabWebViews.forEach { (id, wv) ->
                        wv.visibility = if (id == activeTab.id) View.VISIBLE else View.GONE
                    }

                    onActiveWebViewChanged(webView)
                    viewModel.onActiveWebViewBound(webView, webView.url ?: activeTab.currentUrl)

                    if (activeTab.targetUrl.isNotBlank() &&
                        loadedTargetUrls[activeTab.id] != activeTab.targetUrl
                    ) {
                        loadedTargetUrls[activeTab.id] = activeTab.targetUrl
                        webView.loadUrl(activeTab.targetUrl)
                    }
                } else {
                    onActiveWebViewChanged(null)
                }
            }
        )

        customVideoView?.let { videoView ->
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                factory = { context ->
                    FrameLayout(context).apply {
                        (videoView.parent as? ViewGroup)?.removeView(videoView)
                        addView(
                            videoView,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        )
                    }
                }
            )
        }
    }

    // Re-inject cosmetic / cookie / zapper rules dynamically when settings change
    LaunchedEffect(
        activeTabId,
        settings.adBlockEnabled,
        settings.cosmeticFilterEnabled,
        settings.popupBlockEnabled,
        settings.blockCookiesAndAntiAdblock,
        settings.zappedRules
    ) {
        val activeWv = latestActiveTabId?.let { tabWebViews[it] }
        if (activeWv != null) {
            injectShieldScript(activeWv, settings, activeWv.url.orEmpty())
        }
    }

    LaunchedEffect(activeTabId, isZapperModeActive) {
        val activeWv = latestActiveTabId?.let { tabWebViews[it] }
        activeWv?.evaluateJavascript(AdBlockScripts.buildZapperScript(isZapperModeActive), null)
    }

    LaunchedEffect(activeTabId, isOcrReaderActive) {
        val activeWv = latestActiveTabId?.let { tabWebViews[it] }
        if (activeWv != null && isOcrReaderActive) {
            injectReaderObserverScript(activeWv)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            customViewCallback?.onCustomViewHidden()
            tabWebViews.values.forEach { wv ->
                if (latestSettings.isIncognitoEnabled) {
                    clearIncognitoData(wv)
                }
                hostContainer?.removeView(wv)
                wv.stopLoading()
                wv.destroy()
            }
            tabWebViews.clear()
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createTabWebView(
    context: Context,
    tabId: String,
    latestSettingsProvider: () -> BrowserSettings,
    isOcrReaderActiveProvider: () -> Boolean,
    viewModel: BrowserViewModel,
    onShowCustomView: (View?, WebChromeClient.CustomViewCallback?) -> Unit,
    onHideCustomView: () -> Unit
): WebView {
    return WebView(context).apply {
        val settingsSnapshot = latestSettingsProvider()
        configureWebSettings(
            this,
            settingsSnapshot.desktopMode,
            settingsSnapshot.isIncognitoEnabled,
            settingsSnapshot.smartCacheEnabled
        )
        if (settingsSnapshot.isIncognitoEnabled) {
            clearIncognitoData(this)
        }

        addJavascriptInterface(
            EscudoJsBridge(
                onZapped = { selector ->
                    post {
                        viewModel.onElementZapped(url.orEmpty(), selector)
                    }
                },
                onReaderScrolled = {
                    post {
                        viewModel.onWebViewViewportScrolled(url.orEmpty(), this)
                    }
                },
                onReaderImagesLoaded = {
                    post {
                        viewModel.onWebViewDomImagesReady(url.orEmpty(), this)
                    }
                }
            ),
            "EscudoBridge"
        )

        setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
            val dy = scrollY - oldScrollY
            if (dy > 14) {
                viewModel.onScrollDown()
            } else if (dy < -14) {
                viewModel.onScrollUp()
            }
            if (abs(dy) > 4) {
                viewModel.onWebViewViewportScrolled(url.orEmpty(), this)
            }
        }

        var touchStartY = 0f
        var touchStartScrollY = 0
        setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchStartY = event.y
                    touchStartScrollY = v.scrollY
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaY = event.y - touchStartY
                    if (deltaY > 75f && touchStartScrollY <= 4) {
                        viewModel.onScrollUp()
                        touchStartY = event.y
                    } else if (deltaY < -75f) {
                        viewModel.onScrollDown()
                        touchStartY = event.y
                    }
                }
            }
            false
        }

        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val reqUrl = request?.url?.toString() ?: return null
                val mainHint = request.requestHeaders?.get("Referer")
                val decision = viewModel.evaluateRequest(
                    requestUrl = reqUrl,
                    mainFrameHintUrl = mainHint,
                    isMainFrame = request.isForMainFrame
                )
                return if (decision.blocked) {
                    AdBlockEngine.createEmptyBlockedResponse(reqUrl)
                } else {
                    super.shouldInterceptRequest(view, request)
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val targetUrl = request?.url?.toString() ?: return false
                if (targetUrl.startsWith("intent://", ignoreCase = true) ||
                    targetUrl.startsWith("market://", ignoreCase = true)
                ) {
                    viewModel.recordBlockedPopup(targetUrl)
                    return true
                }
                if (viewModel.isPopupOrRedirectBlocked(targetUrl)) {
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                val safeUrl = url.orEmpty()
                viewModel.onPageStarted(tabId, safeUrl)
                injectShieldScript(view, latestSettingsProvider(), safeUrl)
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                val safeUrl = url.orEmpty()
                injectShieldScript(view, latestSettingsProvider(), safeUrl)
                if (isOcrReaderActiveProvider() || com.example.ocr.NexusOcrNarrator.isNexusToonsUrl(safeUrl)) {
                    injectReaderObserverScript(view)
                }
                viewModel.onWebViewPageReadyForOcr(safeUrl, view)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val safeUrl = url.orEmpty()
                viewModel.onPageFinished(
                    tabId = tabId,
                    url = safeUrl,
                    canGoBack = view?.canGoBack() == true,
                    canGoForward = view?.canGoForward() == true
                )
                injectShieldScript(view, latestSettingsProvider(), safeUrl)
                if (isOcrReaderActiveProvider() || com.example.ocr.NexusOcrNarrator.isNexusToonsUrl(safeUrl)) {
                    injectReaderObserverScript(view)
                }
                viewModel.onWebViewPageReadyForOcr(safeUrl, view)
            }

            override fun doUpdateVisitedHistory(
                view: WebView?,
                url: String?,
                isReload: Boolean
            ) {
                super.doUpdateVisitedHistory(view, url, isReload)
                val safeUrl = url.orEmpty()
                viewModel.onNavigationStateChanged(
                    tabId = tabId,
                    canGoBack = view?.canGoBack() == true,
                    canGoForward = view?.canGoForward() == true
                )
                viewModel.onSpaUrlChanged(tabId, safeUrl, view)
                if (isOcrReaderActiveProvider() || com.example.ocr.NexusOcrNarrator.isNexusToonsUrl(safeUrl)) {
                    injectReaderObserverScript(view)
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    viewModel.onPageError(tabId, error?.description?.toString())
                }
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                super.onProgressChanged(view, newProgress)
                viewModel.onProgressChanged(tabId, newProgress)
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                super.onReceivedTitle(view, title)
                if (!title.isNullOrBlank()) {
                    viewModel.onTitleReceived(tabId, title)
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val hitUrl = view?.hitTestResult?.extra.orEmpty()
                val s = latestSettingsProvider()
                if (s.adBlockEnabled && s.popupBlockEnabled) {
                    viewModel.recordBlockedPopup(hitUrl.ifBlank { "popup://blocked" })
                    return false
                }
                if (hitUrl.startsWith("http://") || hitUrl.startsWith("https://")) {
                    view?.loadUrl(hitUrl)
                }
                return false
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                onShowCustomView(view, callback)
            }

            override fun onHideCustomView() {
                onHideCustomView()
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureWebSettings(
    webView: WebView,
    desktopMode: Boolean,
    incognitoMode: Boolean,
    smartCacheEnabled: Boolean
) {
    val cookieManager = CookieManager.getInstance()
    cookieManager.setAcceptCookie(true)
    cookieManager.setAcceptThirdPartyCookies(webView, !incognitoMode)
    if (!incognitoMode) {
        cookieManager.flush()
    }
    val hasNetwork = BrowserCacheManager.isNetworkAvailable(webView.context)
    val defaultMobileChromeUa = WebSettings.getDefaultUserAgent(webView.context)
        .replace("; wv)", ")")
    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        @Suppress("DEPRECATION")
        databaseEnabled = !incognitoMode
        @Suppress("DEPRECATION")
        saveFormData = !incognitoMode
        cacheMode = when {
            incognitoMode -> WebSettings.LOAD_NO_CACHE
            smartCacheEnabled && !hasNetwork -> WebSettings.LOAD_CACHE_ELSE_NETWORK
            else -> WebSettings.LOAD_DEFAULT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            offscreenPreRaster = smartCacheEnabled
        }
        mediaPlaybackRequiresUserGesture = false
        setSupportMultipleWindows(true)
        javaScriptCanOpenWindowsAutomatically = false
        useWideViewPort = true
        loadWithOverviewMode = true
        builtInZoomControls = true
        displayZoomControls = false
        allowFileAccess = false
        allowContentAccess = true
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        userAgentString = if (desktopMode) DESKTOP_USER_AGENT else defaultMobileChromeUa
    }
}

private fun clearIncognitoData(webView: WebView) {
    try {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        webView.clearCache(true)
        webView.clearHistory()
        webView.clearFormData()
    } catch (_: Exception) {
    }
}

private fun injectShieldScript(
    webView: WebView?,
    settings: BrowserSettings,
    currentUrl: String
) {
    if (webView == null || !settings.adBlockEnabled) return
    val host = AdBlockEngine.extractHost(currentUrl)
    if (host.isNotBlank() && AdBlockEngine.isHostInDomainSet(host, settings.whitelistedDomains)) {
        return
    }
    val script = AdBlockScripts.buildProtectionScript(
        cosmeticFilterEnabled = settings.cosmeticFilterEnabled,
        popupBlockEnabled = settings.popupBlockEnabled,
        blockCookiesAndAntiAdblock = settings.blockCookiesAndAntiAdblock,
        customZappedSelectors = settings.zappedSelectorsForHost(host)
    )
    webView.evaluateJavascript(script, null)
}

private fun injectReaderObserverScript(webView: WebView?) {
    if (webView == null) return
    val js = """
        (function() {
          if (window.__escudoReaderObserverInstalled) return;
          window.__escudoReaderObserverInstalled = true;
          var scrollTimer = null;
          var imgTimer = null;
          document.addEventListener('scroll', function() {
            if (scrollTimer) clearTimeout(scrollTimer);
            scrollTimer = setTimeout(function() {
              try {
                if (window.EscudoBridge && window.EscudoBridge.onReaderScroll) {
                  window.EscudoBridge.onReaderScroll();
                }
              } catch (e) {}
            }, 260);
          }, { passive: true, capture: true });
          document.addEventListener('load', function(e) {
            if (e && e.target && e.target.tagName === 'IMG') {
              if (imgTimer) clearTimeout(imgTimer);
              imgTimer = setTimeout(function() {
                try {
                  if (window.EscudoBridge && window.EscudoBridge.onReaderImagesUpdated) {
                    window.EscudoBridge.onReaderImagesUpdated();
                  }
                } catch (err) {}
              }, 550);
            }
          }, true);
        })();
    """.trimIndent()
    webView.evaluateJavascript(js, null)
}
