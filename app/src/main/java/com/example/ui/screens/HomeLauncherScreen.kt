package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPasteGo
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import coil.compose.SubcomposeAsyncImage
import com.example.R
import com.example.adblock.UrlHelper
import com.example.auth.onGoogleSignInClicked
import com.example.data.BookmarkEntry
import com.example.ui.BrowserUiState
import com.example.ui.BrowserViewModel
import com.example.ui.components.ChromeSyncPromptBanner
import com.example.ui.components.GoogleAvatarBadge
import com.example.ui.components.WindowsTabSwitcherOverlay
import com.example.ui.theme.BabyBlueDeep
import com.example.ui.theme.BabyBlueIce
import com.example.ui.theme.BabyBluePale
import com.example.ui.theme.BabyBluePrimary
import com.example.ui.theme.BabyBlueSoft
import com.example.ui.theme.GlassBorderHighlight
import com.example.ui.theme.GlassBorderTint
import com.example.ui.theme.GlassLightBottom
import com.example.ui.theme.GlassLightTop
import com.example.ui.theme.PureWhite
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.SlateInk
import com.example.ui.theme.SlateInkMuted
import com.example.util.ShortcutHelper
import kotlin.math.absoluteValue

@Composable
fun HomeLauncherScreen(
    uiState: BrowserUiState,
    viewModel: BrowserViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val searchFocusRequester = remember { FocusRequester() }
    val isIncognito = uiState.settings.isIncognitoEnabled
    var isEditingBookmarks by remember { mutableStateOf(false) }
    var showAddBookmarkDialog by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.focusSearchTrigger) {
        if (uiState.focusSearchTrigger > 0L) {
            try {
                searchFocusRequester.requestFocus()
            } catch (_: Exception) {
            }
        }
    }

    val backgroundBrush = if (isIncognito) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFFF1F5FB),
                Color(0xFFE0ECFA),
                Color(0xFFCCE0F7)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                PureWhite,
                BabyBlueIce,
                BabyBluePale.copy(alpha = 0.88f),
                BabyBlueSoft.copy(alpha = 0.55f)
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            BabyBluePrimary.copy(alpha = if (isIncognito) 0.18f else 0.22f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.18f, size.height * 0.08f),
                        radius = size.width * 0.85f
                    ),
                    radius = size.width * 0.85f,
                    center = Offset(size.width * 0.18f, size.height * 0.08f)
                )
            },
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .statusBarsPadding()
        ) {
            // TOP SECTION: Clean Header + Search/URL Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(
                                    Brush.linearGradient(
                                        if (isIncognito) {
                                            listOf(Color(0xFF475569), Color(0xFF1E293B))
                                        } else {
                                            listOf(BabyBluePrimary, BabyBlueDeep)
                                        }
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isIncognito) Icons.Filled.VisibilityOff else Icons.Filled.Shield,
                                contentDescription = stringResource(R.string.app_name),
                                tint = PureWhite,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                color = SlateInk
                            )
                            Text(
                                text = if (isIncognito) {
                                    "Modo Anônimo ativo"
                                } else if (uiState.settings.adBlockEnabled) {
                                    "Sem anúncios • Tela cheia"
                                } else {
                                    "Escudo pausado"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isIncognito) Color(0xFF334155) else ShieldEmerald
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Incognito Mode Toggle Pill
                        Surface(
                            onClick = { viewModel.toggleIncognitoMode() },
                            shape = CircleShape,
                            color = if (isIncognito) {
                                Color(0xFF1E293B)
                            } else {
                                PureWhite.copy(alpha = 0.85f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isIncognito) Color(0xFF334155) else BabyBlueSoft
                            ),
                            shadowElevation = 2.dp,
                            modifier = Modifier.testTag("incognito_toggle_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isIncognito) {
                                        Icons.Filled.VisibilityOff
                                    } else {
                                        Icons.Outlined.VisibilityOff
                                    },
                                    contentDescription = "Modo Anônimo",
                                    tint = if (isIncognito) PureWhite else SlateInkMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Anônimo",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isIncognito) PureWhite else SlateInk
                                )
                            }
                        }

                        // '+' Quick New Tab Button
                        Surface(
                            onClick = { viewModel.openNewTabLauncher() },
                            shape = CircleShape,
                            color = PureWhite.copy(alpha = 0.9f),
                            border = BorderStroke(1.2.dp, BabyBlueSoft),
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("home_new_tab_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = "Nova aba",
                                    tint = BabyBlueDeep,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Open Tabs badge (Windows Task View switcher)
                        if (uiState.tabs.isNotEmpty()) {
                            Surface(
                                onClick = { viewModel.openTabManager() },
                                shape = RoundedCornerShape(10.dp),
                                color = PureWhite.copy(alpha = 0.9f),
                                border = BorderStroke(1.5.dp, BabyBlueDeep),
                                shadowElevation = 2.dp,
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("home_tabs_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${uiState.tabs.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = BabyBlueDeep
                                    )
                                }
                            }
                        }

                        // Shield Settings Pill
                        Surface(
                            onClick = { viewModel.openShieldSheet() },
                            shape = CircleShape,
                            color = PureWhite.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, BabyBlueSoft),
                            shadowElevation = 2.dp,
                            modifier = Modifier.testTag("home_shield_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Tune,
                                    contentDescription = stringResource(R.string.nav_shield),
                                    tint = BabyBlueDeep,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "${uiState.settings.totalAdsBlockedAllTime}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = SlateInk
                                )
                            }
                        }

                        // Google Account Sync Avatar Pill
                        Surface(
                            onClick = { viewModel.openGoogleSyncSheet() },
                            shape = CircleShape,
                            color = PureWhite.copy(alpha = 0.9f),
                            border = BorderStroke(1.dp, BabyBlueSoft),
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("home_google_account_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                GoogleAvatarBadge(
                                    photoUrl = uiState.googleSync.photoUrl,
                                    displayName = uiState.googleSync.displayName,
                                    sizeDp = 30
                                )
                            }
                        }
                    }
                }

                // Chrome-style Google Sync / Connection Update Banner
                ChromeSyncPromptBanner(
                    uiState = uiState,
                    onRefreshConnection = {
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            onAuthSuccess = {
                                viewModel.forceGoogleSync()
                                Toast.makeText(
                                    context,
                                    "Conexão Google atualizada!",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onAuthError = { msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            },
                            scope = scope
                        )
                    },
                    onOpenSyncSheet = { viewModel.openGoogleSyncSheet() },
                    onDismiss = { viewModel.dismissSyncPrompt() }
                )

                // Search / URL Bar at the TOP
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = PureWhite.copy(alpha = 0.94f),
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.2.dp, BabyBlueSoft),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = uiState.urlInput,
                            onValueChange = { viewModel.updateUrlInput(it) },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.url_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = BabyBlueDeep
                                )
                            },
                            trailingIcon = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (uiState.urlInput.isNotEmpty()) {
                                        IconButton(
                                            onClick = { viewModel.updateUrlInput("") },
                                            modifier = Modifier.testTag("clear_url_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Clear,
                                                contentDescription = stringResource(R.string.nav_clear)
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.openUrl(uiState.urlInput) },
                                            modifier = Modifier.testTag("open_url_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                                contentDescription = stringResource(R.string.open_site),
                                                tint = BabyBlueDeep
                                            )
                                        }
                                    }
                                }
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go
                            ),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    if (uiState.urlInput.isNotBlank()) {
                                        viewModel.openUrl(uiState.urlInput)
                                    }
                                }
                            ),
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = BabyBlueDeep,
                                unfocusedBorderColor = BabyBluePale,
                                focusedContainerColor = PureWhite,
                                unfocusedContainerColor = BabyBlueIce.copy(alpha = 0.65f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocusRequester)
                                .testTag("url_input")
                        )

                        Button(
                            onClick = {
                                val pasted = readClipboardText(context)
                                if (!pasted.isNullOrBlank()) {
                                    viewModel.openUrl(pasted)
                                } else if (uiState.urlInput.isNotBlank()) {
                                    viewModel.openUrl(uiState.urlInput)
                                } else {
                                    Toast.makeText(
                                        context,
                                        "Área de transferência vazia. Cole ou digite uma URL.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("paste_and_go_button"),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.Transparent,
                                contentColor = PureWhite
                            )
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            if (isIncognito) {
                                                listOf(Color(0xFF334155), Color(0xFF0F172A))
                                            } else {
                                                listOf(BabyBluePrimary, BabyBlueDeep)
                                            }
                                        ),
                                        shape = RoundedCornerShape(14.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentPasteGo,
                                        contentDescription = null,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isIncognito) {
                                            "Colar e Abrir (Anônimo)"
                                        } else {
                                            stringResource(R.string.paste_and_go)
                                        },
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // MIDDLE SECTION: Android TV-Style Favorites Thumbnail Grid
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Favoritos",
                        style = MaterialTheme.typography.titleMedium,
                        color = SlateInk
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = { showAddBookmarkDialog = true },
                            modifier = Modifier.testTag("add_bookmark_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Adicionar")
                        }
                        if (uiState.settings.bookmarks.isNotEmpty()) {
                            IconButton(
                                onClick = { isEditingBookmarks = !isEditingBookmarks },
                                modifier = Modifier.testTag("edit_bookmarks_button")
                            ) {
                                Icon(
                                    imageVector = if (isEditingBookmarks) Icons.Filled.Close else Icons.Filled.Edit,
                                    contentDescription = "Organizar favoritos",
                                    tint = if (isEditingBookmarks) BabyBlueDeep else SlateInkMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 152.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = uiState.settings.bookmarks,
                        key = { it.url }
                    ) { bookmark ->
                        TvFavoriteThumbnailCard(
                            bookmark = bookmark,
                            isEditing = isEditingBookmarks,
                            onClick = { viewModel.openUrl(bookmark.url, openInNewTab = true) },
                            onPinShortcut = {
                                ShortcutHelper.pinWebsiteToHomeScreen(
                                    context = context,
                                    title = bookmark.title,
                                    url = bookmark.url
                                )
                            },
                            onRemove = { viewModel.removeBookmark(bookmark.url) }
                        )
                    }
                }
            }

            // BOTTOM SECTION: Recentes Pull-Up Drawer Handle
            Surface(
                onClick = { viewModel.openRecentsDrawer() },
                shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                color = Color.Transparent,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(GlassLightTop, GlassLightBottom)
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            listOf(GlassBorderHighlight, GlassBorderTint)
                        ),
                        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                    )
                    .navigationBarsPadding()
                    .testTag("recents_drawer_toggle")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(BabyBlueDeep.copy(alpha = 0.28f))
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(BabyBluePale),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.History,
                                    contentDescription = null,
                                    tint = BabyBlueDeep,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Recentes",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = SlateInk
                                )
                                Text(
                                    text = when {
                                        isIncognito -> "Modo Anônimo: histórico pausado"
                                        uiState.settings.recentUrls.isEmpty() -> "Nenhum site recente ainda"
                                        else -> "${uiState.settings.recentUrls.size} sites visitados"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SlateInkMuted
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowUp,
                            contentDescription = "Abrir gaveta de recentes",
                            tint = BabyBlueDeep
                        )
                    }
                }
            }
        }
    }

    if (uiState.isRecentsDrawerOpen) {
        RecentsDrawerSheet(
            recentUrls = uiState.settings.recentUrls,
            isIncognito = isIncognito,
            onOpenUrl = { url ->
                viewModel.closeRecentsDrawer()
                viewModel.openUrl(url, openInNewTab = true)
            },
            onClearRecents = { viewModel.clearRecentUrls() },
            onDismiss = { viewModel.closeRecentsDrawer() }
        )
    }

    WindowsTabSwitcherOverlay(
        visible = uiState.isTabManagerOpen,
        tabs = uiState.tabs,
        activeTabId = uiState.activeTabId,
        onSelectTab = { viewModel.switchToTab(it) },
        onCloseTab = { viewModel.closeTab(it) },
        onNewTab = { viewModel.openNewTabLauncher() },
        onDismiss = { viewModel.closeTabManager() }
    )

    if (showAddBookmarkDialog) {
        AddBookmarkDialog(
            onConfirm = { title, url ->
                viewModel.addBookmark(title, url)
                showAddBookmarkDialog = false
            },
            onDismiss = { showAddBookmarkDialog = false }
        )
    }
}

@Composable
private fun TvFavoriteThumbnailCard(
    bookmark: BookmarkEntry,
    isEditing: Boolean,
    onClick: () -> Unit,
    onPinShortcut: () -> Unit,
    onRemove: () -> Unit
) {
    val host = remember(bookmark.url) { UrlHelper.displayHostOrUrl(bookmark.url) }
    val faviconUrl = remember(bookmark.url) { UrlHelper.faviconUrl(bookmark.url) }
    val cardGradient = remember(host) { tvCardGradientForHost(host) }
    val monogram = remember(bookmark.title, host) {
        (bookmark.title.firstOrNull() ?: host.firstOrNull() ?: 'W').uppercaseChar().toString()
    }

    Surface(
        onClick = { if (!isEditing) onClick() },
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent,
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f)
            .clip(RoundedCornerShape(20.dp))
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    listOf(PureWhite.copy(alpha = 0.92f), BabyBlueSoft)
                ),
                shape = RoundedCornerShape(20.dp)
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(cardGradient)
        ) {
            // Subtle Android TV top-left spotlight sheen
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                PureWhite.copy(alpha = 0.55f),
                                Color.Transparent
                            ),
                            center = Offset(120f, 80f),
                            radius = 320f
                        )
                    )
            )

            // Centered Site Logo Badge (Android TV channel thumbnail centerpiece)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = PureWhite,
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, PureWhite),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 24.dp)
                    .size(50.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    SubcomposeAsyncImage(
                        model = faviconUrl,
                        contentDescription = bookmark.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp)),
                        loading = {
                            Text(
                                text = monogram,
                                style = MaterialTheme.typography.titleLarge,
                                color = BabyBlueDeep,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        error = {
                            Text(
                                text = monogram,
                                style = MaterialTheme.typography.titleLarge,
                                color = BabyBlueDeep,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    )
                }
            }

            // Bottom TV-style frosted title bar
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                PureWhite.copy(alpha = 0.0f),
                                PureWhite.copy(alpha = 0.88f),
                                PureWhite.copy(alpha = 0.96f)
                            )
                        )
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Column {
                    Text(
                        text = bookmark.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = SlateInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = host,
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateInkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isEditing) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        onClick = onPinShortcut,
                        shape = CircleShape,
                        color = PureWhite.copy(alpha = 0.92f),
                        shadowElevation = 4.dp,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.InstallMobile,
                                contentDescription = "Fixar ${bookmark.title} na tela",
                                tint = BabyBlueDeep,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    Surface(
                        onClick = onRemove,
                        shape = CircleShape,
                        color = PureWhite.copy(alpha = 0.92f),
                        shadowElevation = 4.dp,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Remover ${bookmark.title}",
                                tint = SlateInk,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun tvCardGradientForHost(host: String): Brush {
    val palettes = listOf(
        listOf(Color(0xFFE0F2FE), Color(0xFFBAE6FD)),
        listOf(Color(0xFFECFEFF), Color(0xFFA5F3FC)),
        listOf(Color(0xFFEFF6FF), Color(0xFFBFDBFE)),
        listOf(Color(0xFFF0FDF4), Color(0xFFBAE6FD))
    )
    val index = host.hashCode().absoluteValue % palettes.size
    return Brush.linearGradient(palettes[index])
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecentsDrawerSheet(
    recentUrls: List<String>,
    isIncognito: Boolean,
    onOpenUrl: (String) -> Unit,
    onClearRecents: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite,
        contentColor = SlateInk
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null,
                        tint = BabyBlueDeep
                    )
                    Text(
                        text = "Sites Recentes",
                        style = MaterialTheme.typography.titleLarge
                    )
                }

                if (recentUrls.isNotEmpty()) {
                    TextButton(
                        onClick = onClearRecents,
                        modifier = Modifier.testTag("clear_recent_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Limpar")
                    }
                }
            }

            if (isIncognito) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFF1F5F9),
                    border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VisibilityOff,
                            contentDescription = null,
                            tint = Color(0xFF334155),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Modo Anônimo ativo. Sites abertos agora não são salvos aqui.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF334155)
                        )
                    }
                }
            }

            if (recentUrls.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Seu histórico recente aparecerá aqui.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateInkMuted
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(items = recentUrls, key = { it }) { url ->
                        val host = UrlHelper.displayHostOrUrl(url)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = BabyBlueIce,
                            border = BorderStroke(1.dp, BabyBluePale),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onOpenUrl(url) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = PureWhite,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        SubcomposeAsyncImage(
                                            model = UrlHelper.faviconUrl(url),
                                            contentDescription = host,
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(RoundedCornerShape(6.dp)),
                                            error = {
                                                Icon(
                                                    imageVector = Icons.Filled.History,
                                                    contentDescription = null,
                                                    tint = BabyBlueDeep,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = host,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = url,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SlateInkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddBookmarkDialog(
    onConfirm: (title: String, url: String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Novo Favorito") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Nome do site") },
                    placeholder = { Text("ex: Meu Canal") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL do site") },
                    placeholder = { Text("ex: https://site.com") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (url.isNotBlank()) {
                        onConfirm(title, url)
                    }
                }
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

fun readClipboardText(context: Context): String? {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return null
    if (!clipboard.hasPrimaryClip()) return null
    val item = clipboard.primaryClip?.getItemAt(0) ?: return null
    return item.coerceToText(context)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
}
