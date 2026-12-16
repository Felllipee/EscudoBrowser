package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

class CloudSyncRepository(private val db: FirebaseFirestore) {

    init {
        configurePersistentCache(db)
    }

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("Usuário precisa estar conectado com o Google antes de sincronizar.")
        }
        return uid
    }

    fun observeUserProfile(userId: String): Flow<CloudUserProfileSync?> = flow {
        require(userId.isNotBlank()) { "UID do usuário não pode ser vazio." }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        CloudUserProfileSync::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeBookmarks(userId: String): Flow<List<CloudBookmark>> = flow {
        require(userId.isNotBlank()) { "UID do usuário não pode ser vazio." }
        val path = "users/$userId/bookmarks"
        emitAll(
            db.collection("users").document(userId).collection("bookmarks")
                .orderBy("sortOrder")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudBookmark::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun syncSettingsToCloud(
        settings: BrowserSettings,
        displayName: String?,
        openTabsForSync: List<BookmarkEntry> = settings.syncedTabs
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            val snapshot = userRef.get().await()
            val safeName = displayName?.trim()?.take(120).orEmpty()
            val serializedTabs = if (settings.syncTabsEnabled) {
                openTabsForSync.take(25).map {
                    "${it.title.replace("|", " ").replace("\n", " ").take(45)}|${it.url.take(400)}"
                }
            } else {
                emptyList()
            }
            val syncedRecents = if (settings.syncHistoryEnabled) {
                settings.recentUrls.take(20)
            } else {
                emptyList()
            }

            if (!snapshot.exists()) {
                val createPayload = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "adBlockEnabled" to settings.adBlockEnabled,
                    "cosmeticFilterEnabled" to settings.cosmeticFilterEnabled,
                    "popupBlockEnabled" to settings.popupBlockEnabled,
                    "blockCookiesAndAntiAdblock" to settings.blockCookiesAndAntiAdblock,
                    "desktopMode" to settings.desktopMode,
                    "autoHideToolbar" to settings.autoHideToolbar,
                    "smartCacheEnabled" to settings.smartCacheEnabled,
                    "narrationSpeechRate" to settings.narrationSpeechRate.toDouble().coerceIn(0.6, 2.0),
                    "autoScrollWithNarration" to settings.autoScrollWithNarration,
                    "syncTabsEnabled" to settings.syncTabsEnabled,
                    "syncBookmarksEnabled" to settings.syncBookmarksEnabled,
                    "syncHistoryEnabled" to settings.syncHistoryEnabled,
                    "syncSettingsEnabled" to settings.syncSettingsEnabled,
                    "totalAdsBlockedAllTime" to settings.totalAdsBlockedAllTime.coerceAtLeast(0L),
                    "whitelistedDomains" to settings.whitelistedDomains.take(200),
                    "customBlockedDomains" to settings.customBlockedDomains.take(300),
                    "zappedRules" to settings.zappedRules.take(500),
                    "recentUrls" to syncedRecents,
                    "syncedTabs" to serializedTabs,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safeName.isNotEmpty()) {
                    createPayload["displayName"] = safeName
                }
                userRef.set(createPayload.filterValues { it != null }).await()

                if (settings.syncBookmarksEnabled) {
                    val existingBookmarks = userRef.collection("bookmarks").limit(1).get().await()
                    if (existingBookmarks.isEmpty && settings.bookmarks.isNotEmpty()) {
                        settings.bookmarks.forEachIndexed { index, entry ->
                            upsertBookmarkInternal(uid, entry.title, entry.url, index.toLong())
                        }
                    }
                }
            } else {
                val updatePayload = mutableMapOf<String, Any?>(
                    "adBlockEnabled" to settings.adBlockEnabled,
                    "cosmeticFilterEnabled" to settings.cosmeticFilterEnabled,
                    "popupBlockEnabled" to settings.popupBlockEnabled,
                    "blockCookiesAndAntiAdblock" to settings.blockCookiesAndAntiAdblock,
                    "desktopMode" to settings.desktopMode,
                    "autoHideToolbar" to settings.autoHideToolbar,
                    "smartCacheEnabled" to settings.smartCacheEnabled,
                    "narrationSpeechRate" to settings.narrationSpeechRate.toDouble().coerceIn(0.6, 2.0),
                    "autoScrollWithNarration" to settings.autoScrollWithNarration,
                    "syncTabsEnabled" to settings.syncTabsEnabled,
                    "syncBookmarksEnabled" to settings.syncBookmarksEnabled,
                    "syncHistoryEnabled" to settings.syncHistoryEnabled,
                    "syncSettingsEnabled" to settings.syncSettingsEnabled,
                    "totalAdsBlockedAllTime" to settings.totalAdsBlockedAllTime.coerceAtLeast(0L),
                    "whitelistedDomains" to settings.whitelistedDomains.take(200),
                    "customBlockedDomains" to settings.customBlockedDomains.take(300),
                    "zappedRules" to settings.zappedRules.take(500),
                    "recentUrls" to syncedRecents,
                    "syncedTabs" to serializedTabs,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safeName.isNotEmpty()) {
                    updatePayload["displayName"] = safeName
                }
                userRef.update(updatePayload.filterValues { it != null }).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun refreshFromCloud(
        localSettings: BrowserSettings,
        displayName: String?,
        openTabsForSync: List<BookmarkEntry> = localSettings.syncedTabs
    ): Result<Pair<CloudUserProfileSync?, List<CloudBookmark>>> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            val profileSnap = userRef.get().await()

            if (!profileSnap.exists()) {
                syncSettingsToCloud(localSettings, displayName, openTabsForSync).getOrThrow()
            }

            val updatedProfileSnap = userRef.get().await()
            val profile = updatedProfileSnap.toObject(
                CloudUserProfileSync::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            val bookmarksSnap = userRef.collection("bookmarks")
                .orderBy("sortOrder")
                .get()
                .await()
            val bookmarks = bookmarksSnap.toObjects(
                CloudBookmark::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(profile to bookmarks)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertBookmark(title: String, url: String, sortOrder: Long = 0L): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookmarks"
        return try {
            val uid = requireUserId()
            docPath = upsertBookmarkInternal(uid, title, url, sortOrder)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private suspend fun upsertBookmarkInternal(
        uid: String,
        title: String,
        url: String,
        sortOrder: Long
    ): String {
        val cleanUrl = url.trim().take(1000)
        require(cleanUrl.isNotBlank()) { "URL do favorito não pode ser vazia." }
        val cleanTitle = title.trim().ifBlank { cleanUrl }.take(100)
        val docId = bookmarkIdForUrl(cleanUrl)
        val docRef = db.collection("users").document(uid).collection("bookmarks").document(docId)
        val existing = docRef.get().await()
        if (!existing.exists()) {
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "url" to cleanUrl,
                "sortOrder" to sortOrder.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
        } else {
            docRef.update(
                mapOf(
                    "title" to cleanTitle,
                    "url" to cleanUrl,
                    "sortOrder" to sortOrder.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
        return docRef.path
    }

    suspend fun deleteBookmark(url: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookmarks"
        return try {
            val uid = requireUserId()
            val cleanUrl = url.trim()
            if (cleanUrl.isBlank()) return Result.success(Unit)
            val docId = bookmarkIdForUrl(cleanUrl)
            val docRef = db.collection("users").document(uid).collection("bookmarks").document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    companion object {
        private fun configurePersistentCache(db: FirebaseFirestore) {
            try {
                db.firestoreSettings = firestoreSettings {
                    setLocalCacheSettings(
                        persistentCacheSettings {
                            setSizeBytes(100L * 1024 * 1024)
                        }
                    )
                }
            } catch (_: IllegalStateException) {
            }
        }

        fun bookmarkIdForUrl(url: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(url.trim().toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }.take(28)
        }
    }
}
