package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.browserDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "escudo_web_prefs"
)

data class BookmarkEntry(
    val title: String,
    val url: String
)

data class BrowserSettings(
    val adBlockEnabled: Boolean = true,
    val cosmeticFilterEnabled: Boolean = true,
    val popupBlockEnabled: Boolean = true,
    val blockCookiesAndAntiAdblock: Boolean = true,
    val desktopMode: Boolean = false,
    val autoHideToolbar: Boolean = true,
    val smartCacheEnabled: Boolean = true,
    val narrationSpeechRate: Float = 1.0f,
    val autoScrollWithNarration: Boolean = true,
    val aiOcrTranslateEnabled: Boolean = true,
    val syncTabsEnabled: Boolean = true,
    val syncBookmarksEnabled: Boolean = true,
    val syncHistoryEnabled: Boolean = true,
    val syncSettingsEnabled: Boolean = true,
    val isIncognitoEnabled: Boolean = false,
    val totalAdsBlockedAllTime: Long = 0L,
    val whitelistedDomains: Set<String> = emptySet(),
    val customBlockedDomains: Set<String> = emptySet(),
    val zappedRules: Set<String> = emptySet(), // Format: "host|cssSelector"
    val bookmarks: List<BookmarkEntry> = defaultBookmarks(),
    val recentUrls: List<String> = emptyList(),
    val syncedTabs: List<BookmarkEntry> = emptyList()
) {
    fun zappedSelectorsForHost(host: String): Set<String> {
        if (host.isBlank()) return emptySet()
        val prefix = "${host.lowercase()}|"
        return zappedRules
            .filter { it.startsWith(prefix) }
            .map { it.removePrefix(prefix) }
            .toSet()
    }
}

private fun defaultBookmarks(): List<BookmarkEntry> = listOf(
    BookmarkEntry("NexusToons", "https://nexustoons.com"),
    BookmarkEntry("YouTube", "https://m.youtube.com"),
    BookmarkEntry("YT Music", "https://music.youtube.com"),
    BookmarkEntry("Google Drive", "https://drive.google.com"),
    BookmarkEntry("DuckDuckGo", "https://duckduckgo.com"),
    BookmarkEntry("Wikipedia", "https://pt.wikipedia.org")
)

class BrowserPreferencesRepository(private val context: Context) {

    private object Keys {
        val AD_BLOCK_ENABLED = booleanPreferencesKey("ad_block_enabled")
        val COSMETIC_FILTER_ENABLED = booleanPreferencesKey("cosmetic_filter_enabled")
        val POPUP_BLOCK_ENABLED = booleanPreferencesKey("popup_block_enabled")
        val BLOCK_COOKIES_ANTI_ADBLOCK = booleanPreferencesKey("block_cookies_anti_adblock")
        val DESKTOP_MODE = booleanPreferencesKey("desktop_mode")
        val AUTO_HIDE_TOOLBAR = booleanPreferencesKey("auto_hide_toolbar")
        val SMART_CACHE_ENABLED = booleanPreferencesKey("smart_cache_enabled")
        val NARRATION_SPEECH_RATE = stringPreferencesKey("narration_speech_rate")
        val AUTO_SCROLL_NARRATION = booleanPreferencesKey("auto_scroll_narration")
        val AI_OCR_TRANSLATE_ENABLED = booleanPreferencesKey("ai_ocr_translate_enabled")
        val SYNC_TABS_ENABLED = booleanPreferencesKey("sync_tabs_enabled")
        val SYNC_BOOKMARKS_ENABLED = booleanPreferencesKey("sync_bookmarks_enabled")
        val SYNC_HISTORY_ENABLED = booleanPreferencesKey("sync_history_enabled")
        val SYNC_SETTINGS_ENABLED = booleanPreferencesKey("sync_settings_enabled")
        val INCOGNITO_ENABLED = booleanPreferencesKey("incognito_enabled")
        val TOTAL_ADS_BLOCKED = longPreferencesKey("total_ads_blocked")
        val WHITELISTED_DOMAINS = stringSetPreferencesKey("whitelisted_domains")
        val CUSTOM_BLOCKED_DOMAINS = stringSetPreferencesKey("custom_blocked_domains")
        val ZAPPED_RULES = stringSetPreferencesKey("zapped_rules")
        val BOOKMARKS_SERIALIZED = stringPreferencesKey("bookmarks_serialized")
        val RECENT_URLS_SERIALIZED = stringPreferencesKey("recent_urls_serialized")
        val SYNCED_TABS_SERIALIZED = stringPreferencesKey("synced_tabs_serialized")
    }

    val settingsFlow: Flow<BrowserSettings> = context.browserDataStore.data.map { prefs ->
        val rawBookmarks = prefs[Keys.BOOKMARKS_SERIALIZED]
        val bookmarks = if (rawBookmarks == null) {
            defaultBookmarks()
        } else {
            deserializeBookmarks(rawBookmarks)
        }

        val rawRecent = prefs[Keys.RECENT_URLS_SERIALIZED]
        val recentUrls = if (rawRecent.isNullOrBlank()) {
            emptyList()
        } else {
            rawRecent.split("\n").filter { it.isNotBlank() }
        }

        val rawSyncedTabs = prefs[Keys.SYNCED_TABS_SERIALIZED]
        val syncedTabs = if (rawSyncedTabs.isNullOrBlank()) {
            emptyList()
        } else {
            deserializeBookmarks(rawSyncedTabs)
        }

        val speechRate = prefs[Keys.NARRATION_SPEECH_RATE]?.toFloatOrNull()
            ?.coerceIn(0.6f, 2.0f) ?: 1.0f

        BrowserSettings(
            adBlockEnabled = prefs[Keys.AD_BLOCK_ENABLED] ?: true,
            cosmeticFilterEnabled = prefs[Keys.COSMETIC_FILTER_ENABLED] ?: true,
            popupBlockEnabled = prefs[Keys.POPUP_BLOCK_ENABLED] ?: true,
            blockCookiesAndAntiAdblock = prefs[Keys.BLOCK_COOKIES_ANTI_ADBLOCK] ?: true,
            desktopMode = prefs[Keys.DESKTOP_MODE] ?: false,
            autoHideToolbar = prefs[Keys.AUTO_HIDE_TOOLBAR] ?: true,
            smartCacheEnabled = prefs[Keys.SMART_CACHE_ENABLED] ?: true,
            narrationSpeechRate = speechRate,
            autoScrollWithNarration = prefs[Keys.AUTO_SCROLL_NARRATION] ?: true,
            aiOcrTranslateEnabled = prefs[Keys.AI_OCR_TRANSLATE_ENABLED] ?: true,
            syncTabsEnabled = prefs[Keys.SYNC_TABS_ENABLED] ?: true,
            syncBookmarksEnabled = prefs[Keys.SYNC_BOOKMARKS_ENABLED] ?: true,
            syncHistoryEnabled = prefs[Keys.SYNC_HISTORY_ENABLED] ?: true,
            syncSettingsEnabled = prefs[Keys.SYNC_SETTINGS_ENABLED] ?: true,
            isIncognitoEnabled = prefs[Keys.INCOGNITO_ENABLED] ?: false,
            totalAdsBlockedAllTime = prefs[Keys.TOTAL_ADS_BLOCKED] ?: 0L,
            whitelistedDomains = prefs[Keys.WHITELISTED_DOMAINS] ?: emptySet(),
            customBlockedDomains = prefs[Keys.CUSTOM_BLOCKED_DOMAINS] ?: emptySet(),
            zappedRules = prefs[Keys.ZAPPED_RULES] ?: emptySet(),
            bookmarks = bookmarks,
            recentUrls = recentUrls,
            syncedTabs = syncedTabs
        )
    }

    suspend fun setAdBlockEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.AD_BLOCK_ENABLED] = enabled }
    }

    suspend fun setCosmeticFilterEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.COSMETIC_FILTER_ENABLED] = enabled }
    }

    suspend fun setPopupBlockEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.POPUP_BLOCK_ENABLED] = enabled }
    }

    suspend fun setBlockCookiesAndAntiAdblock(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.BLOCK_COOKIES_ANTI_ADBLOCK] = enabled }
    }

    suspend fun setDesktopMode(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.DESKTOP_MODE] = enabled }
    }

    suspend fun setAutoHideToolbar(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.AUTO_HIDE_TOOLBAR] = enabled }
    }

    suspend fun setSmartCacheEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.SMART_CACHE_ENABLED] = enabled }
    }

    suspend fun setNarrationSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.6f, 2.0f)
        context.browserDataStore.edit { it[Keys.NARRATION_SPEECH_RATE] = clamped.toString() }
    }

    suspend fun setAutoScrollWithNarration(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.AUTO_SCROLL_NARRATION] = enabled }
    }

    suspend fun setAiOcrTranslateEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.AI_OCR_TRANSLATE_ENABLED] = enabled }
    }

    suspend fun setSyncPreferences(
        syncTabs: Boolean? = null,
        syncBookmarks: Boolean? = null,
        syncHistory: Boolean? = null,
        syncSettings: Boolean? = null
    ) {
        context.browserDataStore.edit { prefs ->
            syncTabs?.let { prefs[Keys.SYNC_TABS_ENABLED] = it }
            syncBookmarks?.let { prefs[Keys.SYNC_BOOKMARKS_ENABLED] = it }
            syncHistory?.let { prefs[Keys.SYNC_HISTORY_ENABLED] = it }
            syncSettings?.let { prefs[Keys.SYNC_SETTINGS_ENABLED] = it }
        }
    }

    suspend fun setSyncedTabs(tabs: List<BookmarkEntry>) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.SYNCED_TABS_SERIALIZED] = serializeBookmarks(tabs.take(25))
        }
    }

    suspend fun setIncognitoEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.INCOGNITO_ENABLED] = enabled }
    }

    suspend fun incrementBlockedCount(delta: Long) {
        if (delta <= 0L) return
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.TOTAL_ADS_BLOCKED] ?: 0L
            prefs[Keys.TOTAL_ADS_BLOCKED] = current + delta
        }
    }

    suspend fun toggleWhitelistDomain(domain: String) {
        val clean = domain.trim().lowercase().removePrefix("www.")
        if (clean.isBlank()) return
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.WHITELISTED_DOMAINS] ?: emptySet()
            prefs[Keys.WHITELISTED_DOMAINS] = if (current.contains(clean)) {
                current - clean
            } else {
                current + clean
            }
        }
    }

    suspend fun addCustomBlockedDomain(domain: String) {
        val clean = domain.trim().lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .removePrefix("www.")
        if (clean.isBlank()) return
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_BLOCKED_DOMAINS] ?: emptySet()
            prefs[Keys.CUSTOM_BLOCKED_DOMAINS] = current + clean
        }
    }

    suspend fun removeCustomBlockedDomain(domain: String) {
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_BLOCKED_DOMAINS] ?: emptySet()
            prefs[Keys.CUSTOM_BLOCKED_DOMAINS] = current - domain
        }
    }

    suspend fun addZappedSelector(host: String, selector: String) {
        val cleanHost = host.trim().lowercase().removePrefix("www.")
        val cleanSelector = selector.trim()
        if (cleanHost.isBlank() || cleanSelector.isBlank()) return
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.ZAPPED_RULES] ?: emptySet()
            prefs[Keys.ZAPPED_RULES] = current + "$cleanHost|$cleanSelector"
        }
    }

    suspend fun clearZappedSelectorsForHost(host: String) {
        val prefix = "${host.trim().lowercase().removePrefix("www.")}|"
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.ZAPPED_RULES] ?: emptySet()
            prefs[Keys.ZAPPED_RULES] = current.filterNot { it.startsWith(prefix) }.toSet()
        }
    }

    suspend fun toggleBookmark(title: String, url: String) {
        if (url.isBlank()) return
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.BOOKMARKS_SERIALIZED]?.let { deserializeBookmarks(it) }
                ?: defaultBookmarks()
            val exists = current.any { it.url == url }
            val updated = if (exists) {
                current.filterNot { it.url == url }
            } else {
                val safeTitle = title.ifBlank { url }.replace("|", " ").replace("\n", " ").take(40)
                listOf(BookmarkEntry(safeTitle, url)) + current
            }
            prefs[Keys.BOOKMARKS_SERIALIZED] = serializeBookmarks(updated)
        }
    }

    suspend fun addBookmark(title: String, url: String) {
        if (url.isBlank()) return
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.BOOKMARKS_SERIALIZED]?.let { deserializeBookmarks(it) }
                ?: defaultBookmarks()
            val safeTitle = title.ifBlank { url }.replace("|", " ").replace("\n", " ").take(40)
            val filtered = current.filterNot { it.url == url }
            val updated = listOf(BookmarkEntry(safeTitle, url)) + filtered
            prefs[Keys.BOOKMARKS_SERIALIZED] = serializeBookmarks(updated)
        }
    }

    suspend fun addRecentUrl(url: String) {
        if (url.isBlank()) return
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_URLS_SERIALIZED]
                ?.split("\n")
                ?.filter { it.isNotBlank() }
                ?: emptyList()
            val updated = (listOf(url) + current.filterNot { it == url }).take(10)
            prefs[Keys.RECENT_URLS_SERIALIZED] = updated.joinToString("\n")
        }
    }

    suspend fun clearRecentUrls() {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.RECENT_URLS_SERIALIZED] = ""
        }
    }

    suspend fun applyCloudProfile(profile: CloudUserProfileSync) {
        context.browserDataStore.edit { prefs ->
            if (profile.syncSettingsEnabled) {
                prefs[Keys.AD_BLOCK_ENABLED] = profile.adBlockEnabled
                prefs[Keys.COSMETIC_FILTER_ENABLED] = profile.cosmeticFilterEnabled
                prefs[Keys.POPUP_BLOCK_ENABLED] = profile.popupBlockEnabled
                prefs[Keys.BLOCK_COOKIES_ANTI_ADBLOCK] = profile.blockCookiesAndAntiAdblock
                prefs[Keys.DESKTOP_MODE] = profile.desktopMode
                prefs[Keys.AUTO_HIDE_TOOLBAR] = profile.autoHideToolbar
                prefs[Keys.SMART_CACHE_ENABLED] = profile.smartCacheEnabled
                prefs[Keys.NARRATION_SPEECH_RATE] =
                    profile.narrationSpeechRate.toFloat().coerceIn(0.6f, 2.0f).toString()
                prefs[Keys.AUTO_SCROLL_NARRATION] = profile.autoScrollWithNarration
                prefs[Keys.WHITELISTED_DOMAINS] = profile.whitelistedDomains.toSet()
                prefs[Keys.CUSTOM_BLOCKED_DOMAINS] = profile.customBlockedDomains.toSet()
                prefs[Keys.ZAPPED_RULES] = profile.zappedRules.toSet()
            }
            prefs[Keys.SYNC_TABS_ENABLED] = profile.syncTabsEnabled
            prefs[Keys.SYNC_BOOKMARKS_ENABLED] = profile.syncBookmarksEnabled
            prefs[Keys.SYNC_HISTORY_ENABLED] = profile.syncHistoryEnabled
            prefs[Keys.SYNC_SETTINGS_ENABLED] = profile.syncSettingsEnabled
            val localCount = prefs[Keys.TOTAL_ADS_BLOCKED] ?: 0L
            prefs[Keys.TOTAL_ADS_BLOCKED] = maxOf(localCount, profile.totalAdsBlockedAllTime)
            if (profile.syncHistoryEnabled && profile.recentUrls.isNotEmpty()) {
                prefs[Keys.RECENT_URLS_SERIALIZED] = profile.recentUrls.take(10).joinToString("\n")
            }
            if (profile.syncTabsEnabled && profile.syncedTabs.isNotEmpty()) {
                prefs[Keys.SYNCED_TABS_SERIALIZED] = profile.syncedTabs.take(25).joinToString("\n")
            }
        }
    }

    suspend fun applyCloudBookmarks(bookmarks: List<BookmarkEntry>) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.BOOKMARKS_SERIALIZED] = serializeBookmarks(bookmarks)
        }
    }

    private fun serializeBookmarks(list: List<BookmarkEntry>): String {
        return list.joinToString("\n") { "${it.title.replace("|", " ")}|${it.url}" }
    }

    private fun deserializeBookmarks(raw: String): List<BookmarkEntry> {
        if (raw.isBlank()) return emptyList()
        return raw.split("\n").mapNotNull { line ->
            val sep = line.indexOf('|')
            if (sep <= 0) null
            else BookmarkEntry(
                title = line.substring(0, sep),
                url = line.substring(sep + 1)
            )
        }
    }
}
