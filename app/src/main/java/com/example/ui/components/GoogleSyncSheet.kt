package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import coil.compose.SubcomposeAsyncImage
import com.example.adblock.UrlHelper
import com.example.auth.onGoogleSignInClicked
import com.example.auth.signOutGoogle
import com.example.data.GoogleServicesCatalog
import com.example.ui.BrowserUiState
import com.example.ui.BrowserViewModel
import com.example.ui.theme.BabyBlueDeep
import com.example.ui.theme.BabyBlueIce
import com.example.ui.theme.BabyBluePale
import com.example.ui.theme.BabyBluePrimary
import com.example.ui.theme.BabyBlueSoft
import com.example.ui.theme.PureWhite
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.SlateInk
import com.example.ui.theme.SlateInkMuted
import com.example.ui.theme.ThreatCoral

@Composable
fun ChromeSyncPromptBanner(
    uiState: BrowserUiState,
    onRefreshConnection: () -> Unit,
    onOpenSyncSheet: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sync = uiState.googleSync
    if (!sync.showConnectionPrompt && sync.syncError == null) return

    val hasError = sync.syncError != null
    Surface(
        onClick = onOpenSyncSheet,
        shape = RoundedCornerShape(18.dp),
        color = PureWhite.copy(alpha = 0.88f),
        shadowElevation = 4.dp,
        border = BorderStroke(
            1.dp,
            if (hasError) ThreatCoral.copy(alpha = 0.45f) else BabyBlueSoft
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("chrome_sync_prompt_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GoogleAvatarBadge(
                photoUrl = sync.photoUrl,
                displayName = sync.displayName,
                sizeDp = 34
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (hasError) {
                        "Atualizar conexão com o Google"
                    } else {
                        "Serviços Google sincronizados"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = SlateInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = sync.syncError ?: sync.email.ifBlank { sync.lastSyncedLabel },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hasError) ThreatCoral else SlateInkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = onRefreshConnection,
                modifier = Modifier.testTag("banner_refresh_google_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Sync,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Atualizar")
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dispensar aviso",
                    tint = SlateInkMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun GoogleAvatarBadge(
    photoUrl: String?,
    displayName: String,
    sizeDp: Int = 34
) {
    val initial = remember(displayName) {
        (displayName.firstOrNull() ?: 'G').uppercaseChar().toString()
    }
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(listOf(BabyBluePrimary, BabyBlueDeep))
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!photoUrl.isNullOrBlank()) {
            SubcomposeAsyncImage(
                model = photoUrl,
                contentDescription = displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(sizeDp.dp)
                    .clip(CircleShape),
                error = {
                    Text(
                        text = initial,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = PureWhite
                    )
                }
            )
        } else {
            Text(
                text = initial,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = PureWhite
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GoogleSyncSheet(
    uiState: BrowserUiState,
    viewModel: BrowserViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isRefreshingCredential by remember { mutableStateOf(false) }

    val sync = uiState.googleSync
    val settings = uiState.settings

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite,
        contentColor = SlateInk
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GoogleAvatarBadge(
                    photoUrl = sync.photoUrl,
                    displayName = sync.displayName,
                    sizeDp = 50
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = sync.displayName.ifBlank { "Conta Google" },
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (sync.email.isNotBlank()) {
                        Text(
                            text = sync.email,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateInkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudDone,
                            contentDescription = null,
                            tint = if (sync.isGoogleConnected) ShieldEmerald else SlateInkMuted,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = sync.lastSyncedLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (sync.isGoogleConnected) ShieldEmerald else SlateInkMuted
                        )
                    }
                }
            }

            if (!sync.isGoogleConnected) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = BabyBlueIce,
                    border = BorderStroke(1.dp, BabyBlueSoft),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Você está navegando sem vincular uma conta Google. Favoritos, histórico e regras ficam salvos apenas neste aparelho até você conectar uma conta.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateInkMuted,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Chrome-style granular sync categories
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = BabyBlueIce,
                border = BorderStroke(1.dp, BabyBluePale),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Sincronização completa tipo Chrome",
                        style = MaterialTheme.typography.titleSmall,
                        color = SlateInk
                    )
                    SyncCategoryToggleRow(
                        icon = Icons.Filled.Bookmarks,
                        label = "Favoritos (${settings.bookmarks.size})",
                        checked = settings.syncBookmarksEnabled,
                        onCheckedChange = { viewModel.setSyncPreferences(syncBookmarks = it) }
                    )
                    SyncCategoryToggleRow(
                        icon = Icons.Filled.Tab,
                        label = "Abas abertas (${uiState.tabs.size.coerceAtLeast(settings.syncedTabs.size)})",
                        checked = settings.syncTabsEnabled,
                        onCheckedChange = { viewModel.setSyncPreferences(syncTabs = it) }
                    )
                    SyncCategoryToggleRow(
                        icon = Icons.Filled.History,
                        label = "Histórico recente (${settings.recentUrls.size})",
                        checked = settings.syncHistoryEnabled,
                        onCheckedChange = { viewModel.setSyncPreferences(syncHistory = it) }
                    )
                    SyncCategoryToggleRow(
                        icon = Icons.Filled.Settings,
                        label = "Escudo, Cache e Narração OCR",
                        checked = settings.syncSettingsEnabled,
                        onCheckedChange = { viewModel.setSyncPreferences(syncSettings = it) }
                    )

                    if (settings.syncedTabs.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { viewModel.restoreSyncedTabs() },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenInBrowser,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restaurar ${settings.syncedTabs.size} abas sincronizadas")
                        }
                    }
                }
            }

            // All Google Services Hub
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Serviços Google conectados",
                    style = MaterialTheme.typography.titleSmall,
                    color = SlateInk
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GoogleServicesCatalog.services.forEach { service ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = BabyBlueIce,
                            border = BorderStroke(1.dp, BabyBlueSoft),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    viewModel.openUrl(service.url, openInNewTab = true)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SubcomposeAsyncImage(
                                    model = UrlHelper.faviconUrl(service.url),
                                    contentDescription = service.name,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    error = {
                                        Text(
                                            text = service.name.first().toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = BabyBlueDeep,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                )
                                Text(
                                    text = service.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SlateInk
                                )
                            }
                        }
                    }
                }
            }

            if (sync.syncError != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ThreatCoral.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, ThreatCoral.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = sync.syncError,
                        style = MaterialTheme.typography.bodySmall,
                        color = ThreatCoral,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Button(
                onClick = {
                    isRefreshingCredential = true
                    onGoogleSignInClicked(
                        context = context,
                        credentialManager = credentialManager,
                        onAuthSuccess = {
                            isRefreshingCredential = false
                            viewModel.forceGoogleSync()
                            Toast.makeText(
                                context,
                                "Conexão Google atualizada e sincronizada!",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onAuthError = { msg ->
                            isRefreshingCredential = false
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        },
                        scope = scope,
                        onAuthCancelled = {
                            isRefreshingCredential = false
                        }
                    )
                },
                enabled = !isRefreshingCredential && !sync.isSyncing,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BabyBlueDeep,
                    contentColor = PureWhite
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("refresh_google_connection_button")
            ) {
                if (isRefreshingCredential) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = PureWhite,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Atualizando conexão...")
                } else {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (sync.isGoogleConnected) {
                            "Atualizar conexão Google / Trocar conta"
                        } else {
                            "Vincular conta Google agora"
                        }
                    )
                }
            }

            if (sync.isGoogleConnected) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.forceGoogleSync() },
                        enabled = !sync.isSyncing,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("sync_now_button")
                    ) {
                        if (sync.isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sincronizar")
                    }

                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            signOutGoogle(credentialManager = credentialManager, scope = scope)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("sign_out_google_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = null,
                            tint = ThreatCoral,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Desconectar", color = ThreatCoral)
                    }
                }
            }

            HorizontalDivider(color = BabyBluePale)
            Text(
                text = if (sync.isGoogleConnected) {
                    "O cache persistente offline (100 MB) mantém seus dados e serviços Google sincronizados mesmo sem internet."
                } else {
                    "Se preferir, continue usando sem conta ou vincule seu Google acima a qualquer momento para sincronizar em nuvem."
                },
                style = MaterialTheme.typography.labelSmall,
                color = SlateInkMuted
            )
        }
    }
}

@Composable
private fun SyncCategoryToggleRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = BabyBlueDeep,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = SlateInk
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
