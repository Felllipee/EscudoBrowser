package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudUserProfileSync(
    val userId: String = "",
    val displayName: String = "",
    val adBlockEnabled: Boolean = true,
    val cosmeticFilterEnabled: Boolean = true,
    val popupBlockEnabled: Boolean = true,
    val blockCookiesAndAntiAdblock: Boolean = true,
    val desktopMode: Boolean = false,
    val autoHideToolbar: Boolean = true,
    val smartCacheEnabled: Boolean = true,
    val narrationSpeechRate: Double = 1.0,
    val autoScrollWithNarration: Boolean = true,
    val syncTabsEnabled: Boolean = true,
    val syncBookmarksEnabled: Boolean = true,
    val syncHistoryEnabled: Boolean = true,
    val syncSettingsEnabled: Boolean = true,
    val totalAdsBlockedAllTime: Long = 0L,
    val whitelistedDomains: List<String> = emptyList(),
    val customBlockedDomains: List<String> = emptyList(),
    val zappedRules: List<String> = emptyList(),
    val recentUrls: List<String> = emptyList(),
    val syncedTabs: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudBookmark(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val url: String = "",
    val sortOrder: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class GoogleServiceShortcut(
    val name: String,
    val subtitle: String,
    val url: String
)

object GoogleServicesCatalog {
    val services = listOf(
        GoogleServiceShortcut("Gmail", "E-mail", "https://mail.google.com"),
        GoogleServiceShortcut("Drive", "Arquivos", "https://drive.google.com"),
        GoogleServiceShortcut("YouTube", "Vídeos", "https://m.youtube.com"),
        GoogleServiceShortcut("YT Music", "Músicas", "https://music.youtube.com"),
        GoogleServiceShortcut("Docs", "Documentos", "https://docs.google.com"),
        GoogleServiceShortcut("Fotos", "Galeria", "https://photos.google.com"),
        GoogleServiceShortcut("Agenda", "Eventos", "https://calendar.google.com"),
        GoogleServiceShortcut("Tradutor", "Idiomas", "https://translate.google.com"),
        GoogleServiceShortcut("Keep", "Notas", "https://keep.google.com"),
        GoogleServiceShortcut("Maps", "Mapas", "https://maps.google.com")
    )
}
