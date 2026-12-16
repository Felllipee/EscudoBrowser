package com.example.ui

import android.app.Application
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.adblock.AdBlockEngine
import com.example.adblock.BlockDecision
import com.example.adblock.BlockedRequestLog
import com.example.adblock.UrlHelper
import com.example.data.BookmarkEntry
import com.example.data.BrowserCacheManager
import com.example.data.BrowserPreferencesRepository
import com.example.data.BrowserSettings
import com.example.data.CloudBookmark
import com.example.data.CloudSyncRepository
import com.example.data.CloudUserProfileSync
import com.example.ocr.NexusOcrNarrator
import com.example.ocr.NexusOcrUiState
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val targetUrl: String,
    val currentUrl: String = targetUrl,
    val title: String = UrlHelper.displayHostOrUrl(targetUrl),
    val isLoading: Boolean = true,
    val loadProgress: Int = 10,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val pageBlockedCount: Int = 0,
    val errorMessage: String? = null
)

data class GoogleSyncStatus(
    val isGoogleConnected: Boolean = false,
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val isSyncing: Boolean = false,
    val lastSyncedLabel: String = "Sincronizado agora",
    val syncError: String? = null,
    val showConnectionPrompt: Boolean = true
)

sealed interface CloudStreamState<out T> {
    data object Loading : CloudStreamState<Nothing>
    data class Success<T>(val data: T) : CloudStreamState<T>
    data class Error(val message: String) : CloudStreamState<Nothing>
}

data class BrowserUiState(
    val isBrowserActive: Boolean = false,
    val tabs: List<BrowserTab> = emptyList(),
    val activeTabId: String? = null,
    val closedTabIds: Set<String> = emptySet(),
    val urlInput: String = "",
    val currentUrl: String = "",
    val pageTitle: String = "",
    val isLoading: Boolean = false,
    val loadProgress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isImmersiveFullscreen: Boolean = true,
    val controlsVisible: Boolean = false,
    val lastControlInteractionMs: Long = 0L,
    val isEditingUrl: Boolean = false,
    val isZapperModeActive: Boolean = false,
    val isInPipMode: Boolean = false,
    val pageBlockedCount: Int = 0,
    val sessionBlockedCount: Int = 0,
    val recentBlockedLogs: List<BlockedRequestLog> = emptyList(),
    val isShieldSheetOpen: Boolean = false,
    val isRecentsDrawerOpen: Boolean = false,
    val isTabManagerOpen: Boolean = false,
    val isGoogleSyncSheetOpen: Boolean = false,
    val focusSearchTrigger: Long = 0L,
    val cacheSizeLabel: String = "0 KB",
    val errorMessage: String? = null,
    val settings: BrowserSettings = BrowserSettings(),
    val googleSync: GoogleSyncStatus = GoogleSyncStatus()
)

class BrowserViewModel(
    application: Application,
    private val userId: String,
    private val cloudSyncRepository: CloudSyncRepository
) : AndroidViewModel(application) {

    private val repository = BrowserPreferencesRepository(application.applicationContext)
    val nexusNarrator = NexusOcrNarrator(application.applicationContext, viewModelScope)
    val nexusOcrState: StateFlow<NexusOcrUiState> = nexusNarrator.state

    private val _uiState = MutableStateFlow(BrowserUiState())
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    @Volatile
    private var latestSettings: BrowserSettings = BrowserSettings()

    @Volatile
    private var activeMainFrameUrl: String = ""

    private var pendingPersistCount = 0L
    private var persistJob: Job? = null
    private var cloudPushJob: Job? = null
    private var initializedCloudDoc = false

    val cloudProfileState: StateFlow<CloudStreamState<CloudUserProfileSync?>> =
        cloudSyncRepository.observeUserProfile(userId)
            .map<CloudUserProfileSync?, CloudStreamState<CloudUserProfileSync?>> { CloudStreamState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                emit(CloudStreamState.Error(rootError.message ?: "Falha ao sincronizar perfil"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = CloudStreamState.Loading
            )

    val cloudBookmarksState: StateFlow<CloudStreamState<List<CloudBookmark>>> =
        cloudSyncRepository.observeBookmarks(userId)
            .map<List<CloudBookmark>, CloudStreamState<List<CloudBookmark>>> { CloudStreamState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                emit(CloudStreamState.Error(rootError.message ?: "Falha ao sincronizar favoritos"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = CloudStreamState.Loading
            )

    init {
        BrowserCacheManager.ensureImageCacheConfigured(application.applicationContext)
        refreshUserMetaFromAuth()
        refreshCacheSize()

        viewModelScope.launch {
            repository.settingsFlow.collect { settings ->
                latestSettings = settings
                nexusNarrator.updateSettings(
                    speechRate = settings.narrationSpeechRate,
                    autoScroll = settings.autoScrollWithNarration,
                    aiTranslate = settings.aiOcrTranslateEnabled
                )
                _uiState.update { it.copy(settings = settings) }
            }
        }

        if (userId.isNotBlank()) {
            viewModelScope.launch {
                cloudProfileState.collect { streamState ->
                    when (streamState) {
                        is CloudStreamState.Loading -> {
                            _uiState.update {
                                it.copy(googleSync = it.googleSync.copy(isSyncing = true))
                            }
                        }

                        is CloudStreamState.Success -> {
                            val profile = streamState.data
                            if (profile != null) {
                                initializedCloudDoc = true
                                repository.applyCloudProfile(profile)
                                _uiState.update {
                                    it.copy(
                                        googleSync = it.googleSync.copy(
                                            isSyncing = false,
                                            syncError = null,
                                            lastSyncedLabel = formatCurrentSyncTime()
                                        )
                                    )
                                }
                            } else if (!initializedCloudDoc) {
                                initializedCloudDoc = true
                                val currentLocal = repository.settingsFlow.first()
                                val result = cloudSyncRepository.syncSettingsToCloud(
                                    settings = currentLocal,
                                    displayName = _uiState.value.googleSync.displayName,
                                    openTabsForSync = currentOpenTabsAsBookmarks()
                                )
                                _uiState.update {
                                    it.copy(
                                        googleSync = it.googleSync.copy(
                                            isSyncing = false,
                                            syncError = result.exceptionOrNull()?.localizedMessage,
                                            lastSyncedLabel = if (result.isSuccess) {
                                                formatCurrentSyncTime()
                                            } else {
                                                it.googleSync.lastSyncedLabel
                                            }
                                        )
                                    )
                                }
                            }
                        }

                        is CloudStreamState.Error -> {
                            _uiState.update {
                                it.copy(
                                    googleSync = it.googleSync.copy(
                                        isSyncing = false,
                                        syncError = streamState.message
                                    )
                                )
                            }
                        }
                    }
                }
            }

            viewModelScope.launch {
                cloudBookmarksState.collect { streamState ->
                    if (streamState is CloudStreamState.Success &&
                        streamState.data.isNotEmpty() &&
                        latestSettings.syncBookmarksEnabled
                    ) {
                        val mapped = streamState.data.map {
                            BookmarkEntry(title = it.title, url = it.url)
                        }
                        repository.applyCloudBookmarks(mapped)
                    }
                }
            }
        }
    }

    override fun onCleared() {
        nexusNarrator.release()
        super.onCleared()
    }

    private fun currentOpenTabsAsBookmarks(): List<BookmarkEntry> {
        val state = _uiState.value
        if (state.tabs.isEmpty()) return state.settings.syncedTabs
        return state.tabs.map {
            BookmarkEntry(
                title = it.title.ifBlank { UrlHelper.displayHostOrUrl(it.currentUrl) },
                url = it.currentUrl
            )
        }
    }

    fun refreshUserMetaFromAuth() {
        val user = Firebase.auth.currentUser
        val connected = user != null && userId.isNotBlank()
        _uiState.update {
            it.copy(
                googleSync = it.googleSync.copy(
                    isGoogleConnected = connected,
                    userId = user?.uid ?: userId,
                    displayName = if (connected) {
                        user?.displayName.orEmpty().ifBlank {
                            user?.email?.substringBefore("@") ?: "Conta Google"
                        }
                    } else {
                        "Modo Local"
                    },
                    email = if (connected) user?.email.orEmpty() else "",
                    photoUrl = if (connected) user?.photoUrl?.toString() else null,
                    lastSyncedLabel = if (connected) {
                        it.googleSync.lastSyncedLabel
                    } else {
                        "Sem conta Google vinculada"
                    },
                    showConnectionPrompt = if (connected) it.googleSync.showConnectionPrompt else false
                )
            )
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                BrowserCacheManager.calculateCacheSizeBytes(getApplication())
            }
            _uiState.update {
                it.copy(cacheSizeLabel = BrowserCacheManager.formatByteSize(bytes))
            }
        }
    }

    fun clearAppCache(activeWebView: WebView?) {
        BrowserCacheManager.clearAllCaches(getApplication(), activeWebView)
        refreshCacheSize()
    }

    fun openGoogleSyncSheet() {
        refreshUserMetaFromAuth()
        _uiState.update { it.copy(isGoogleSyncSheetOpen = true) }
    }

    fun closeGoogleSyncSheet() {
        _uiState.update { it.copy(isGoogleSyncSheetOpen = false) }
    }

    fun dismissSyncPrompt() {
        _uiState.update {
            it.copy(googleSync = it.googleSync.copy(showConnectionPrompt = false))
        }
    }

    fun forceGoogleSync() {
        if (userId.isBlank() || Firebase.auth.currentUser == null) return
        viewModelScope.launch {
            refreshUserMetaFromAuth()
            _uiState.update {
                it.copy(googleSync = it.googleSync.copy(isSyncing = true, syncError = null))
            }
            val currentLocal = repository.settingsFlow.first()
            val displayName = _uiState.value.googleSync.displayName
            val tabsSnapshot = currentOpenTabsAsBookmarks()
            if (!latestSettings.isIncognitoEnabled && tabsSnapshot.isNotEmpty()) {
                repository.setSyncedTabs(tabsSnapshot)
            }
            val pushResult = cloudSyncRepository.syncSettingsToCloud(
                settings = currentLocal,
                displayName = displayName,
                openTabsForSync = tabsSnapshot
            )
            if (pushResult.isFailure) {
                _uiState.update {
                    it.copy(
                        googleSync = it.googleSync.copy(
                            isSyncing = false,
                            syncError = pushResult.exceptionOrNull()?.localizedMessage
                                ?: "Erro ao enviar dados para a nuvem"
                        )
                    )
                }
                return@launch
            }
            val refreshResult = cloudSyncRepository.refreshFromCloud(
                localSettings = currentLocal,
                displayName = displayName,
                openTabsForSync = tabsSnapshot
            )
            refreshResult.onSuccess { (profile, bookmarks) ->
                if (profile != null) {
                    repository.applyCloudProfile(profile)
                }
                if (bookmarks.isNotEmpty() && currentLocal.syncBookmarksEnabled) {
                    repository.applyCloudBookmarks(
                        bookmarks.map { BookmarkEntry(title = it.title, url = it.url) }
                    )
                }
                _uiState.update {
                    it.copy(
                        googleSync = it.googleSync.copy(
                            isSyncing = false,
                            syncError = null,
                            showConnectionPrompt = false,
                            lastSyncedLabel = formatCurrentSyncTime()
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        googleSync = it.googleSync.copy(
                            isSyncing = false,
                            syncError = err.localizedMessage ?: "Falha ao atualizar conexão Google"
                        )
                    )
                }
            }
        }
    }

    fun restoreSyncedTabs() {
        val synced = _uiState.value.settings.syncedTabs
        if (synced.isEmpty()) return
        val existingUrls = _uiState.value.tabs.map { it.currentUrl }.toSet()
        val toAdd = synced.filter { it.url.isNotBlank() && it.url !in existingUrls }
        if (toAdd.isEmpty()) {
            _uiState.value.tabs.firstOrNull()?.let { switchToTab(it.id) }
            return
        }
        val newTabs = toAdd.map { entry ->
            BrowserTab(
                targetUrl = entry.url,
                currentUrl = entry.url,
                title = entry.title.ifBlank { UrlHelper.displayHostOrUrl(entry.url) }
            )
        }
        val firstNew = newTabs.first()
        activeMainFrameUrl = firstNew.currentUrl
        _uiState.update { state ->
            state.copy(
                tabs = state.tabs + newTabs,
                activeTabId = firstNew.id,
                isBrowserActive = true,
                isGoogleSyncSheetOpen = false,
                currentUrl = firstNew.currentUrl,
                urlInput = firstNew.currentUrl,
                pageTitle = firstNew.title,
                isImmersiveFullscreen = true,
                controlsVisible = false
            )
        }
    }

    private fun scheduleCloudSettingsPush() {
        if (userId.isBlank()) return
        cloudPushJob?.cancel()
        cloudPushJob = viewModelScope.launch {
            delay(450L)
            val tabsSnapshot = currentOpenTabsAsBookmarks()
            if (!latestSettings.isIncognitoEnabled && latestSettings.syncTabsEnabled && _uiState.value.tabs.isNotEmpty()) {
                repository.setSyncedTabs(tabsSnapshot)
            }
            val snapshot = repository.settingsFlow.first()
            val result = cloudSyncRepository.syncSettingsToCloud(
                settings = snapshot,
                displayName = _uiState.value.googleSync.displayName,
                openTabsForSync = tabsSnapshot
            )
            _uiState.update {
                it.copy(
                    googleSync = it.googleSync.copy(
                        syncError = result.exceptionOrNull()?.localizedMessage,
                        lastSyncedLabel = if (result.isSuccess) {
                            formatCurrentSyncTime()
                        } else {
                            it.googleSync.lastSyncedLabel
                        }
                    )
                )
            }
        }
    }

    private fun formatCurrentSyncTime(): String {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        return "Sincronizado às ${fmt.format(Date())}"
    }

    fun updateUrlInput(input: String) {
        _uiState.update { it.copy(urlInput = input) }
    }

    fun openUrl(rawInput: String, openInNewTab: Boolean = false) {
        val normalized = UrlHelper.normalizeInputToUrl(rawInput)
        if (normalized.isBlank()) return

        activeMainFrameUrl = normalized
        _uiState.update { state ->
            val currentActive = state.tabs.find { it.id == state.activeTabId }
            val updatedTabs: List<BrowserTab>
            val targetTabId: String
            if (currentActive == null || openInNewTab) {
                val newTab = BrowserTab(
                    targetUrl = normalized,
                    currentUrl = normalized,
                    title = UrlHelper.displayHostOrUrl(normalized)
                )
                updatedTabs = state.tabs + newTab
                targetTabId = newTab.id
            } else {
                targetTabId = currentActive.id
                updatedTabs = state.tabs.map { tab ->
                    if (tab.id == targetTabId) {
                        tab.copy(
                            targetUrl = normalized,
                            currentUrl = normalized,
                            title = UrlHelper.displayHostOrUrl(normalized),
                            isLoading = true,
                            loadProgress = 10,
                            pageBlockedCount = 0,
                            errorMessage = null
                        )
                    } else {
                        tab
                    }
                }
            }

            state.copy(
                isBrowserActive = true,
                tabs = updatedTabs,
                activeTabId = targetTabId,
                urlInput = normalized,
                currentUrl = normalized,
                pageTitle = UrlHelper.displayHostOrUrl(normalized),
                isLoading = true,
                loadProgress = 10,
                pageBlockedCount = 0,
                errorMessage = null,
                isImmersiveFullscreen = true,
                controlsVisible = false,
                isTabManagerOpen = false,
                isGoogleSyncSheetOpen = false,
                isZapperModeActive = false
            )
        }

        nexusNarrator.onActivePageChanged(normalized, null)

        if (!latestSettings.isIncognitoEnabled) {
            viewModelScope.launch {
                repository.addRecentUrl(normalized)
                scheduleCloudSettingsPush()
            }
        }
    }

    fun openNewTabLauncher() {
        nexusNarrator.stopNarration()
        _uiState.update {
            it.copy(
                isBrowserActive = false,
                activeTabId = null,
                urlInput = "",
                isImmersiveFullscreen = false,
                controlsVisible = false,
                isTabManagerOpen = false,
                isShieldSheetOpen = false,
                isGoogleSyncSheetOpen = false,
                isZapperModeActive = false,
                focusSearchTrigger = System.currentTimeMillis()
            )
        }
    }

    fun switchToTab(tabId: String) {
        var nextUrl = ""
        _uiState.update { state ->
            val tab = state.tabs.find { it.id == tabId } ?: return@update state
            activeMainFrameUrl = tab.currentUrl
            nextUrl = tab.currentUrl
            state.copy(
                isBrowserActive = true,
                activeTabId = tab.id,
                urlInput = tab.currentUrl,
                currentUrl = tab.currentUrl,
                pageTitle = tab.title,
                isLoading = tab.isLoading,
                loadProgress = tab.loadProgress,
                canGoBack = tab.canGoBack,
                canGoForward = tab.canGoForward,
                pageBlockedCount = tab.pageBlockedCount,
                errorMessage = tab.errorMessage,
                isTabManagerOpen = false,
                isImmersiveFullscreen = true,
                controlsVisible = false,
                isZapperModeActive = false
            )
        }
        if (nextUrl.isNotBlank()) {
            nexusNarrator.onActivePageChanged(nextUrl, null)
        }
    }

    fun closeTab(tabId: String) {
        _uiState.update { state ->
            val remaining = state.tabs.filterNot { it.id == tabId }
            val nextClosed = state.closedTabIds + tabId
            if (remaining.isEmpty()) {
                activeMainFrameUrl = ""
                nexusNarrator.stopNarration()
                state.copy(
                    tabs = emptyList(),
                    activeTabId = null,
                    closedTabIds = nextClosed,
                    isBrowserActive = false,
                    isTabManagerOpen = false,
                    isImmersiveFullscreen = false,
                    controlsVisible = false,
                    currentUrl = "",
                    urlInput = "",
                    isZapperModeActive = false
                )
            } else if (state.activeTabId == tabId) {
                val fallback = remaining.last()
                activeMainFrameUrl = fallback.currentUrl
                nexusNarrator.onActivePageChanged(fallback.currentUrl, null)
                state.copy(
                    tabs = remaining,
                    activeTabId = fallback.id,
                    closedTabIds = nextClosed,
                    urlInput = fallback.currentUrl,
                    currentUrl = fallback.currentUrl,
                    pageTitle = fallback.title,
                    isLoading = fallback.isLoading,
                    loadProgress = fallback.loadProgress,
                    canGoBack = fallback.canGoBack,
                    canGoForward = fallback.canGoForward,
                    pageBlockedCount = fallback.pageBlockedCount,
                    errorMessage = fallback.errorMessage
                )
            } else {
                state.copy(
                    tabs = remaining,
                    closedTabIds = nextClosed
                )
            }
        }
        scheduleCloudSettingsPush()
    }

    fun acknowledgeClosedTab(tabId: String) {
        _uiState.update { it.copy(closedTabIds = it.closedTabIds - tabId) }
    }

    fun goHome() {
        nexusNarrator.stopNarration()
        _uiState.update {
            it.copy(
                isBrowserActive = false,
                isImmersiveFullscreen = false,
                controlsVisible = false,
                isShieldSheetOpen = false,
                isTabManagerOpen = false,
                isZapperModeActive = false,
                errorMessage = null
            )
        }
    }

    fun onActiveWebViewBound(webView: WebView?, url: String) {
        if (url.isNotBlank()) {
            nexusNarrator.onActivePageChanged(url, webView, _uiState.value.pageTitle)
        }
    }

    fun onWebViewViewportScrolled(url: String, webView: WebView?) {
        nexusNarrator.onWebViewScrollEvent(url, webView)
    }

    fun onWebViewDomImagesReady(url: String, webView: WebView?) {
        nexusNarrator.onDomImagesUpdated(url, webView)
    }

    fun onWebViewPageReadyForOcr(url: String, webView: WebView?) {
        val state = _uiState.value
        nexusNarrator.onActivePageChanged(url, webView, state.pageTitle)
        nexusNarrator.onPageSettled(url, webView, state.pageTitle)
    }

    fun onSpaUrlChanged(tabId: String, url: String, webView: WebView?) {
        if (url.isBlank() || url == "about:blank") return
        val isActive = tabId == _uiState.value.activeTabId
        if (isActive) {
            activeMainFrameUrl = url
            nexusNarrator.onActivePageChanged(url, webView, _uiState.value.pageTitle)
            nexusNarrator.onPageSettled(url, webView, _uiState.value.pageTitle)
        }
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == tabId) tab.copy(currentUrl = url) else tab
            }
            if (tabId == state.activeTabId) {
                state.copy(tabs = updatedTabs, currentUrl = url, urlInput = url)
            } else {
                state.copy(tabs = updatedTabs)
            }
        }
    }

    fun toggleNexusNarration(webView: WebView?) {
        nexusNarrator.toggleNarration(webView)
    }

    fun rescanNexusOcr(webView: WebView?) {
        nexusNarrator.rescanNow(webView)
    }

    fun toggleManualOcrMode(webView: WebView? = null) {
        val next = !nexusNarrator.state.value.isReaderAvailable
        nexusNarrator.setReaderEnabled(next, webView)
    }

    fun setControlsVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                controlsVisible = visible,
                lastControlInteractionMs = if (visible) System.currentTimeMillis() else it.lastControlInteractionMs
            )
        }
    }

    fun onScrollDown() {
        val current = _uiState.value
        if (current.isEditingUrl || current.isShieldSheetOpen || current.isTabManagerOpen || current.isZapperModeActive) return
        if (current.controlsVisible) {
            _uiState.update { it.copy(controlsVisible = false) }
        }
    }

    fun onScrollUp() {
        val current = _uiState.value
        if (current.isInPipMode) return
        val now = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                controlsVisible = true,
                lastControlInteractionMs = now
            )
        }
    }

    fun touchControls() {
        _uiState.update { it.copy(lastControlInteractionMs = System.currentTimeMillis()) }
    }

    fun setEditingUrl(editing: Boolean) {
        _uiState.update {
            it.copy(
                isEditingUrl = editing,
                lastControlInteractionMs = System.currentTimeMillis()
            )
        }
    }

    fun setInPipMode(inPip: Boolean) {
        _uiState.update {
            it.copy(
                isInPipMode = inPip,
                controlsVisible = if (inPip) false else it.controlsVisible,
                isTabManagerOpen = if (inPip) false else it.isTabManagerOpen,
                isShieldSheetOpen = if (inPip) false else it.isShieldSheetOpen
            )
        }
    }

    fun toggleImmersiveFullscreen() {
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            val nextFullscreen = !state.isImmersiveFullscreen
            state.copy(
                isImmersiveFullscreen = nextFullscreen,
                controlsVisible = !nextFullscreen,
                lastControlInteractionMs = now
            )
        }
    }

    fun openShieldSheet() {
        refreshCacheSize()
        _uiState.update { it.copy(isShieldSheetOpen = true) }
    }

    fun closeShieldSheet() {
        _uiState.update { it.copy(isShieldSheetOpen = false) }
    }

    fun openTabManager() {
        _uiState.update { it.copy(isTabManagerOpen = true) }
    }

    fun closeTabManager() {
        _uiState.update { it.copy(isTabManagerOpen = false) }
    }

    fun toggleZapperMode() {
        _uiState.update {
            val next = !it.isZapperModeActive
            it.copy(
                isZapperModeActive = next,
                isShieldSheetOpen = false,
                controlsVisible = !next
            )
        }
    }

    fun exitZapperMode() {
        _uiState.update { it.copy(isZapperModeActive = false) }
    }

    fun onElementZapped(url: String, selector: String) {
        val host = AdBlockEngine.extractHost(url)
        if (host.isNotBlank() && selector.isNotBlank()) {
            viewModelScope.launch {
                repository.addZappedSelector(host, selector)
                scheduleCloudSettingsPush()
            }
        }
        _uiState.update { it.copy(isZapperModeActive = false) }
    }

    fun clearZappedElementsForCurrentSite() {
        val host = AdBlockEngine.extractHost(_uiState.value.currentUrl)
        if (host.isNotBlank()) {
            viewModelScope.launch {
                repository.clearZappedSelectorsForHost(host)
                scheduleCloudSettingsPush()
            }
        }
    }

    fun evaluateRequest(requestUrl: String, mainFrameHintUrl: String?, isMainFrame: Boolean): BlockDecision {
        val settings = latestSettings
        val decision = AdBlockEngine.shouldBlockRequest(
            requestUrl = requestUrl,
            mainFrameUrl = mainFrameHintUrl ?: activeMainFrameUrl,
            isMainFrame = isMainFrame,
            adBlockEnabled = settings.adBlockEnabled,
            customBlockedDomains = settings.customBlockedDomains,
            whitelistedDomains = settings.whitelistedDomains
        )
        if (decision.blocked) {
            recordBlocked(
                BlockedRequestLog(
                    host = decision.host.ifBlank { UrlHelper.displayHostOrUrl(requestUrl) },
                    url = requestUrl,
                    reason = decision.reason
                )
            )
        }
        return decision
    }

    fun isPopupOrRedirectBlocked(targetUrl: String): Boolean {
        val settings = latestSettings
        if (!settings.adBlockEnabled) return false
        val mainHost = AdBlockEngine.extractHost(activeMainFrameUrl)
        if (mainHost.isNotBlank() && AdBlockEngine.isHostInDomainSet(mainHost, settings.whitelistedDomains)) {
            return false
        }
        val blocked = AdBlockEngine.isKnownPopupOrAdRedirect(targetUrl, settings.customBlockedDomains)
        if (blocked) {
            recordBlocked(
                BlockedRequestLog(
                    host = AdBlockEngine.extractHost(targetUrl).ifBlank { "pop-up" },
                    url = targetUrl,
                    reason = "Redirecionamento bloqueado"
                )
            )
        }
        return blocked
    }

    fun recordBlockedPopup(targetUrl: String) {
        recordBlocked(
            BlockedRequestLog(
                host = AdBlockEngine.extractHost(targetUrl).ifBlank { "Janela pop-up" },
                url = targetUrl,
                reason = "Pop-up bloqueado"
            )
        )
    }

    private fun recordBlocked(log: BlockedRequestLog) {
        viewModelScope.launch {
            _uiState.update { state ->
                val updatedLogs = (listOf(log) + state.recentBlockedLogs).take(40)
                val updatedTabs = state.tabs.map { tab ->
                    if (tab.id == state.activeTabId) {
                        tab.copy(pageBlockedCount = tab.pageBlockedCount + 1)
                    } else {
                        tab
                    }
                }
                state.copy(
                    tabs = updatedTabs,
                    pageBlockedCount = state.pageBlockedCount + 1,
                    sessionBlockedCount = state.sessionBlockedCount + 1,
                    recentBlockedLogs = updatedLogs
                )
            }
            pendingPersistCount += 1L
            if (persistJob?.isActive != true) {
                persistJob = viewModelScope.launch {
                    delay(1500L)
                    val delta = pendingPersistCount
                    pendingPersistCount = 0L
                    repository.incrementBlockedCount(delta)
                    scheduleCloudSettingsPush()
                }
            }
        }
    }

    fun onPageStarted(tabId: String, url: String) {
        if (tabId == _uiState.value.activeTabId) {
            activeMainFrameUrl = url
            nexusNarrator.onActivePageChanged(url, null)
        }
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(
                        currentUrl = url,
                        isLoading = true,
                        pageBlockedCount = 0,
                        errorMessage = null
                    )
                } else {
                    tab
                }
            }
            if (tabId == state.activeTabId) {
                state.copy(
                    tabs = updatedTabs,
                    currentUrl = url,
                    urlInput = url,
                    isLoading = true,
                    pageBlockedCount = 0,
                    errorMessage = null
                )
            } else {
                state.copy(tabs = updatedTabs)
            }
        }
        if (!latestSettings.isIncognitoEnabled && url.isNotBlank()) {
            viewModelScope.launch {
                repository.addRecentUrl(url)
                scheduleCloudSettingsPush()
            }
        }
    }

    fun onPageFinished(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {
        if (tabId == _uiState.value.activeTabId && url.isNotBlank()) {
            activeMainFrameUrl = url
        }
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(
                        currentUrl = url.ifBlank { tab.currentUrl },
                        isLoading = false,
                        loadProgress = 100,
                        canGoBack = canGoBack,
                        canGoForward = canGoForward
                    )
                } else {
                    tab
                }
            }
            if (tabId == state.activeTabId) {
                state.copy(
                    tabs = updatedTabs,
                    currentUrl = url.ifBlank { state.currentUrl },
                    urlInput = url.ifBlank { state.urlInput },
                    isLoading = false,
                    loadProgress = 100,
                    canGoBack = canGoBack,
                    canGoForward = canGoForward
                )
            } else {
                state.copy(tabs = updatedTabs)
            }
        }
        if (tabId == _uiState.value.activeTabId && !latestSettings.isIncognitoEnabled) {
            scheduleCloudSettingsPush()
        }
        refreshCacheSize()
    }

    fun onProgressChanged(tabId: String, progress: Int) {
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(loadProgress = progress, isLoading = progress in 1..99)
                } else {
                    tab
                }
            }
            if (tabId == state.activeTabId) {
                state.copy(
                    tabs = updatedTabs,
                    loadProgress = progress,
                    isLoading = progress in 1..99
                )
            } else {
                state.copy(tabs = updatedTabs)
            }
        }
    }

    fun onTitleReceived(tabId: String, title: String) {
        if (title.isBlank()) return
        if (tabId == _uiState.value.activeTabId) {
            nexusNarrator.onActivePageChanged(_uiState.value.currentUrl, null, title)
        }
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == tabId) tab.copy(title = title) else tab
            }
            if (tabId == state.activeTabId) {
                state.copy(tabs = updatedTabs, pageTitle = title)
            } else {
                state.copy(tabs = updatedTabs)
            }
        }
    }

    fun onNavigationStateChanged(tabId: String, canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == tabId) tab.copy(canGoBack = canGoBack, canGoForward = canGoForward) else tab
            }
            if (tabId == state.activeTabId) {
                state.copy(tabs = updatedTabs, canGoBack = canGoBack, canGoForward = canGoForward)
            } else {
                state.copy(tabs = updatedTabs)
            }
        }
    }

    fun onPageError(tabId: String, description: String?) {
        val msg = description ?: "Não foi possível carregar a página."
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == tabId) tab.copy(isLoading = false, errorMessage = msg) else tab
            }
            if (tabId == state.activeTabId) {
                state.copy(tabs = updatedTabs, isLoading = false, errorMessage = msg)
            } else {
                state.copy(tabs = updatedTabs)
            }
        }
    }

    fun setAdBlockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAdBlockEnabled(enabled)
            scheduleCloudSettingsPush()
        }
    }

    fun setCosmeticFilterEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setCosmeticFilterEnabled(enabled)
            scheduleCloudSettingsPush()
        }
    }

    fun setPopupBlockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setPopupBlockEnabled(enabled)
            scheduleCloudSettingsPush()
        }
    }

    fun setBlockCookiesAndAntiAdblock(enabled: Boolean) {
        viewModelScope.launch {
            repository.setBlockCookiesAndAntiAdblock(enabled)
            scheduleCloudSettingsPush()
        }
    }

    fun setDesktopMode(enabled: Boolean) {
        viewModelScope.launch {
            repository.setDesktopMode(enabled)
            scheduleCloudSettingsPush()
        }
    }

    fun setAutoHideToolbar(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutoHideToolbar(enabled)
            scheduleCloudSettingsPush()
        }
    }

    fun setSmartCacheEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setSmartCacheEnabled(enabled)
            scheduleCloudSettingsPush()
        }
    }

    fun setNarrationSpeechRate(rate: Float) {
        viewModelScope.launch {
            repository.setNarrationSpeechRate(rate)
            scheduleCloudSettingsPush()
        }
    }

    fun setAutoScrollWithNarration(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutoScrollWithNarration(enabled)
            scheduleCloudSettingsPush()
        }
    }

    fun setAiOcrTranslateEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAiOcrTranslateEnabled(enabled)
        }
    }

    fun setSyncPreferences(
        syncTabs: Boolean? = null,
        syncBookmarks: Boolean? = null,
        syncHistory: Boolean? = null,
        syncSettings: Boolean? = null
    ) {
        viewModelScope.launch {
            repository.setSyncPreferences(syncTabs, syncBookmarks, syncHistory, syncSettings)
            scheduleCloudSettingsPush()
        }
    }

    fun toggleIncognitoMode() {
        val next = !latestSettings.isIncognitoEnabled
        viewModelScope.launch { repository.setIncognitoEnabled(next) }
    }

    fun setIncognitoMode(enabled: Boolean) {
        viewModelScope.launch { repository.setIncognitoEnabled(enabled) }
    }

    fun openRecentsDrawer() {
        _uiState.update { it.copy(isRecentsDrawerOpen = true) }
    }

    fun closeRecentsDrawer() {
        _uiState.update { it.copy(isRecentsDrawerOpen = false) }
    }

    fun addBookmark(title: String, rawUrl: String) {
        val normalized = UrlHelper.normalizeInputToUrl(rawUrl)
        if (normalized.isBlank()) return
        val safeTitle = title.trim().ifBlank { UrlHelper.displayHostOrUrl(normalized) }.take(100)
        viewModelScope.launch {
            repository.addBookmark(safeTitle, normalized)
            if (userId.isNotBlank() && latestSettings.syncBookmarksEnabled) {
                cloudSyncRepository.upsertBookmark(
                    title = safeTitle,
                    url = normalized,
                    sortOrder = 0L
                )
            }
        }
    }

    fun toggleWhitelistForCurrentSite() {
        val host = AdBlockEngine.extractHost(_uiState.value.currentUrl)
        if (host.isNotBlank()) {
            viewModelScope.launch {
                repository.toggleWhitelistDomain(host)
                scheduleCloudSettingsPush()
            }
        }
    }

    fun addCustomBlockedDomain(domain: String) {
        viewModelScope.launch {
            repository.addCustomBlockedDomain(domain)
            scheduleCloudSettingsPush()
        }
    }

    fun removeCustomBlockedDomain(domain: String) {
        viewModelScope.launch {
            repository.removeCustomBlockedDomain(domain)
            scheduleCloudSettingsPush()
        }
    }

    fun toggleBookmarkCurrentPage() {
        val state = _uiState.value
        val url = state.currentUrl
        if (url.isBlank()) return
        val currentlyBookmarked = state.settings.bookmarks.any { it.url == url }
        val title = state.pageTitle.ifBlank { UrlHelper.displayHostOrUrl(url) }.take(100)
        viewModelScope.launch {
            repository.toggleBookmark(title, url)
            if (userId.isNotBlank() && latestSettings.syncBookmarksEnabled) {
                if (currentlyBookmarked) {
                    cloudSyncRepository.deleteBookmark(url)
                } else {
                    cloudSyncRepository.upsertBookmark(title, url, sortOrder = 0L)
                }
            }
        }
    }

    fun removeBookmark(url: String) {
        viewModelScope.launch {
            repository.toggleBookmark("", url)
            if (userId.isNotBlank() && latestSettings.syncBookmarksEnabled) {
                cloudSyncRepository.deleteBookmark(url)
            }
        }
    }

    fun clearRecentUrls() {
        viewModelScope.launch {
            repository.clearRecentUrls()
            scheduleCloudSettingsPush()
        }
    }
}
