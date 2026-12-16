package com.example.ui.screens

import android.app.Activity
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentPasteGo
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.RemoveModerator
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.R
import com.example.adblock.AdBlockEngine
import com.example.adblock.UrlHelper
import com.example.ui.BrowserUiState
import com.example.ui.BrowserViewModel
import com.example.ui.components.BrowserWebView
import com.example.ui.components.NexusReaderOverlay
import com.example.ui.components.WindowsTabSwitcherOverlay
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import kotlinx.coroutines.delay

@Composable
fun FullscreenBrowserScreen(
    uiState: BrowserUiState,
    viewModel: BrowserViewModel,
    onEnterPip: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    val ocrState by viewModel.nexusOcrState.collectAsStateWithLifecycle()
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isVideoFullscreen by remember { mutableStateOf(false) }

    val effectiveFullscreen = (uiState.isImmersiveFullscreen || isVideoFullscreen) && !uiState.isInPipMode
    LaunchedEffect(effectiveFullscreen) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (effectiveFullscreen) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(
        uiState.controlsVisible,
        uiState.lastControlInteractionMs,
        uiState.isEditingUrl,
        uiState.isShieldSheetOpen,
        uiState.isTabManagerOpen,
        uiState.settings.autoHideToolbar
    ) {
        if (uiState.controlsVisible &&
            uiState.settings.autoHideToolbar &&
            !uiState.isEditingUrl &&
            !uiState.isShieldSheetOpen &&
            !uiState.isTabManagerOpen
        ) {
            delay(3500L)
            viewModel.setControlsVisible(false)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val window = (context as? Activity)?.window ?: return@onDispose
            val controller = WindowCompat.getInsetsController(window, view)
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    BackHandler(enabled = true) {
        when {
            uiState.isZapperModeActive -> viewModel.exitZapperMode()
            uiState.isTabManagerOpen -> viewModel.closeTabManager()
            uiState.isShieldSheetOpen -> viewModel.closeShieldSheet()
            uiState.controlsVisible && uiState.isImmersiveFullscreen ->
                viewModel.setControlsVisible(false)
            webViewRef?.canGoBack() == true -> webViewRef?.goBack()
            else -> viewModel.goHome()
        }
    }

    val currentHost = remember(uiState.currentUrl) {
        AdBlockEngine.extractHost(uiState.currentUrl)
    }
    val isCurrentWhitelisted = remember(currentHost, uiState.settings.whitelistedDomains) {
        currentHost.isNotBlank() &&
            AdBlockEngine.isHostInDomainSet(currentHost, uiState.settings.whitelistedDomains)
    }
    val isBookmarked = remember(uiState.currentUrl, uiState.settings.bookmarks) {
        uiState.settings.bookmarks.any { it.url == uiState.currentUrl }
    }

    val showOverlays = !isVideoFullscreen && !uiState.isInPipMode

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PureWhite)
    ) {
        // Multi-Tab Fullscreen WebView Host
        BrowserWebView(
            tabs = uiState.tabs,
            activeTabId = uiState.activeTabId,
            closedTabIds = uiState.closedTabIds,
            isZapperModeActive = uiState.isZapperModeActive,
            isOcrReaderActive = ocrState.isReaderAvailable,
            settings = uiState.settings,
            viewModel = viewModel,
            onActiveWebViewChanged = { webViewRef = it },
            onCustomVideoFullscreenChanged = { isVideoFullscreen = it },
            modifier = Modifier.fillMaxSize()
        )

        // Slim progress bar
        if (showOverlays && uiState.isLoading && uiState.loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { uiState.loadProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.TopCenter),
                color = BabyBluePrimary,
                trackColor = PureWhite.copy(alpha = 0.35f)
            )
        }

        // Main-frame error overlay
        if (showOverlays && uiState.errorMessage != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .widthIn(max = 380.dp),
                shape = RoundedCornerShape(22.dp),
                color = PureWhite,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Falha ao abrir página",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = uiState.errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { webViewRef?.reload() }) {
                            Text("Tentar novamente")
                        }
                        Surface(
                            onClick = { viewModel.goHome() },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "Início",
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }

        // Zapper Mode Active Banner
        AnimatedVisibility(
            visible = showOverlays && uiState.isZapperModeActive,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 18.dp, start = 16.dp, end = 16.dp)
        ) {
            FrostedGlassSurface(shape = RoundedCornerShape(20.dp)) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoFixHigh,
                        contentDescription = null,
                        tint = BabyBlueDeep,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Toque no banner ou item que deseja ocultar",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateInk,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { viewModel.exitZapperMode() },
                        modifier = Modifier.testTag("cancel_zapper_button")
                    ) {
                        Text("Cancelar")
                    }
                }
            }
        }

        // Subtle frosted glass corner dot when controls are hidden
        AnimatedVisibility(
            visible = showOverlays && !uiState.controlsVisible && !uiState.isZapperModeActive,
            enter = fadeIn(tween(260, delayMillis = 120)) + scaleIn(initialScale = 0.8f),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.8f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 14.dp, bottom = 14.dp)
        ) {
            DisposableEffect(Unit) {
                onDispose { viewModel.nexusNarrator.updateOverlayExclusionRect("floating_shield_pill", null) }
            }
            Surface(
                onClick = { viewModel.onScrollUp() },
                shape = CircleShape,
                color = PureWhite.copy(alpha = 0.44f),
                shadowElevation = 4.dp,
                border = BorderStroke(
                    1.dp,
                    Brush.linearGradient(
                        listOf(
                            PureWhite.copy(alpha = 0.85f),
                            BabyBluePrimary.copy(alpha = 0.45f)
                        )
                    )
                ),
                modifier = Modifier
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            val b = coords.boundsInWindow()
                            viewModel.nexusNarrator.updateOverlayExclusionRect(
                                "floating_shield_pill",
                                android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
                            )
                        }
                    }
                    .testTag("floating_shield_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (uiState.settings.adBlockEnabled && !isCurrentWhitelisted) {
                            Icons.Filled.Shield
                        } else {
                            Icons.Outlined.RemoveModerator
                        },
                        contentDescription = stringResource(R.string.nav_exit_fullscreen),
                        tint = if (uiState.settings.adBlockEnabled && !isCurrentWhitelisted) {
                            ShieldEmerald
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${uiState.pageBlockedCount}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = SlateInk.copy(alpha = 0.85f)
                    )
                }
            }
        }

        // Top Frosted Glass URL, Paste, Bookmark & Tab Switcher Bar
        AnimatedVisibility(
            visible = showOverlays && uiState.controlsVisible && !uiState.isZapperModeActive,
            enter = fadeIn(tween(220)) +
                slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) { -it } +
                scaleIn(
                    initialScale = 0.92f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
            exit = fadeOut(tween(200)) +
                slideOutVertically(tween(220)) { -it } +
                scaleOut(targetScale = 0.94f, animationSpec = tween(200)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .then(
                    if (uiState.isImmersiveFullscreen) Modifier.padding(top = 14.dp)
                    else Modifier.statusBarsPadding().padding(top = 8.dp)
                )
                .padding(horizontal = 14.dp)
        ) {
            DisposableEffect(Unit) {
                onDispose { viewModel.nexusNarrator.updateOverlayExclusionRect("browser_top_bar", null) }
            }
            FrostedGlassSurface(
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            val b = coords.boundsInWindow()
                            viewModel.nexusNarrator.updateOverlayExclusionRect(
                                "browser_top_bar",
                                android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
                            )
                        }
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            viewModel.touchControls()
                            viewModel.goHome()
                        },
                        modifier = Modifier.testTag("home_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Home,
                            contentDescription = stringResource(R.string.nav_home),
                            tint = SlateInk
                        )
                    }

                    if (uiState.settings.isIncognitoEnabled) {
                        Icon(
                            imageVector = Icons.Filled.VisibilityOff,
                            contentDescription = "Modo Anônimo",
                            tint = SlateInk,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    } else if (UrlHelper.isHttps(uiState.currentUrl)) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = "Conexão segura",
                            tint = ShieldEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }

                    BasicTextField(
                        value = uiState.urlInput,
                        onValueChange = {
                            viewModel.touchControls()
                            viewModel.updateUrlInput(it)
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = SlateInk
                        ),
                        cursorBrush = SolidColor(BabyBlueDeep),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                focusManager.clearFocus()
                                viewModel.setEditingUrl(false)
                                if (uiState.urlInput.isNotBlank()) {
                                    viewModel.openUrl(uiState.urlInput)
                                }
                            }
                        ),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (uiState.urlInput.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.url_hint),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                innerTextField()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 10.dp)
                            .onFocusChanged { focusState ->
                                viewModel.setEditingUrl(focusState.isFocused)
                            }
                            .testTag("browser_url_input")
                    )

                    IconButton(
                        onClick = {
                            viewModel.touchControls()
                            val pasted = readClipboardText(context)
                            if (!pasted.isNullOrBlank()) {
                                focusManager.clearFocus()
                                viewModel.setEditingUrl(false)
                                viewModel.openUrl(pasted)
                            } else {
                                Toast.makeText(
                                    context,
                                    "Nada copiado na área de transferência",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier.testTag("browser_paste_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentPasteGo,
                            contentDescription = stringResource(R.string.nav_paste),
                            tint = BabyBlueDeep
                        )
                    }

                    IconButton(
                        onClick = {
                            viewModel.touchControls()
                            viewModel.toggleBookmarkCurrentPage()
                        },
                        modifier = Modifier.testTag("bookmark_button")
                    ) {
                        Icon(
                            imageVector = if (isBookmarked) {
                                Icons.Filled.Bookmark
                            } else {
                                Icons.Outlined.BookmarkBorder
                            },
                            contentDescription = stringResource(R.string.nav_bookmark),
                            tint = if (isBookmarked) BabyBlueDeep else SlateInk.copy(alpha = 0.7f)
                        )
                    }

                    // Quick '+' New Tab Button
                    Surface(
                        onClick = {
                            viewModel.touchControls()
                            viewModel.openNewTabLauncher()
                        },
                        shape = CircleShape,
                        color = PureWhite.copy(alpha = 0.72f),
                        border = BorderStroke(1.2.dp, BabyBlueSoft),
                        modifier = Modifier
                            .padding(end = 5.dp)
                            .size(30.dp)
                            .testTag("browser_new_tab_button")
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

                    // Glass Windows Tab Switcher Badge
                    Surface(
                        onClick = {
                            viewModel.touchControls()
                            viewModel.openTabManager()
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = PureWhite.copy(alpha = 0.72f),
                        border = BorderStroke(1.5.dp, BabyBlueDeep),
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(width = 30.dp, height = 30.dp)
                            .testTag("tab_manager_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "${uiState.tabs.size.coerceAtLeast(1)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = BabyBlueDeep
                            )
                        }
                    }
                }
            }
        }

        // Bottom Frosted Glass Navigation Pill
        AnimatedVisibility(
            visible = showOverlays && uiState.controlsVisible && !uiState.isZapperModeActive,
            enter = fadeIn(tween(220)) +
                slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) { it } +
                scaleIn(
                    initialScale = 0.86f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
            exit = fadeOut(tween(200)) +
                slideOutVertically(tween(220)) { it } +
                scaleOut(targetScale = 0.90f, animationSpec = tween(200)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 16.dp)
        ) {
            DisposableEffect(Unit) {
                onDispose { viewModel.nexusNarrator.updateOverlayExclusionRect("browser_bottom_bar", null) }
            }
            FrostedGlassSurface(
                shape = CircleShape,
                modifier = Modifier.onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        val b = coords.boundsInWindow()
                        viewModel.nexusNarrator.updateOverlayExclusionRect(
                            "browser_bottom_bar",
                            android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
                        )
                    }
                }
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = {
                            viewModel.touchControls()
                            if (webViewRef?.canGoBack() == true) {
                                webViewRef?.goBack()
                            } else {
                                viewModel.goHome()
                            }
                        },
                        modifier = Modifier.testTag("nav_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back),
                            tint = SlateInk
                        )
                    }

                    IconButton(
                        onClick = {
                            viewModel.touchControls()
                            webViewRef?.goForward()
                        },
                        enabled = uiState.canGoForward,
                        modifier = Modifier.testTag("nav_forward_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = stringResource(R.string.nav_forward),
                            tint = if (uiState.canGoForward) SlateInk else SlateInk.copy(alpha = 0.35f)
                        )
                    }

                    IconButton(
                        onClick = {
                            viewModel.touchControls()
                            webViewRef?.reload()
                        },
                        modifier = Modifier.testTag("nav_reload_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.nav_reload),
                            tint = SlateInk
                        )
                    }

                    IconButton(
                        onClick = {
                            viewModel.touchControls()
                            onEnterPip()
                        },
                        modifier = Modifier.testTag("pip_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PictureInPictureAlt,
                            contentDescription = "Janela Flutuante",
                            tint = SlateInk
                        )
                    }

                    IconButton(
                        onClick = {
                            viewModel.touchControls()
                            viewModel.toggleImmersiveFullscreen()
                        },
                        modifier = Modifier.testTag("toggle_fullscreen_button")
                    ) {
                        Icon(
                            imageVector = if (uiState.isImmersiveFullscreen) {
                                Icons.Filled.FullscreenExit
                            } else {
                                Icons.Filled.Fullscreen
                            },
                            contentDescription = stringResource(R.string.nav_fullscreen),
                            tint = BabyBlueDeep
                        )
                    }

                    IconButton(
                        onClick = {
                            viewModel.touchControls()
                            viewModel.toggleManualOcrMode(webViewRef)
                        },
                        modifier = Modifier.testTag("dock_ocr_toggle_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RecordVoiceOver,
                            contentDescription = "Ativar ou ocultar leitor OCR com narração",
                            tint = if (ocrState.isReaderAvailable) ShieldEmerald else SlateInk
                        )
                    }

                    Surface(
                        onClick = {
                            viewModel.touchControls()
                            viewModel.openShieldSheet()
                        },
                        shape = CircleShape,
                        color = if (uiState.settings.adBlockEnabled && !isCurrentWhitelisted) {
                            PureWhite.copy(alpha = 0.72f)
                        } else {
                            Color.Transparent
                        },
                        border = BorderStroke(
                            1.dp,
                            if (uiState.settings.adBlockEnabled && !isCurrentWhitelisted) {
                                ShieldEmerald.copy(alpha = 0.45f)
                            } else {
                                GlassBorderTint
                            }
                        ),
                        modifier = Modifier.testTag("dock_shield_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (uiState.settings.adBlockEnabled && !isCurrentWhitelisted) {
                                    Icons.Filled.Shield
                                } else {
                                    Icons.Outlined.RemoveModerator
                                },
                                contentDescription = stringResource(R.string.nav_shield),
                                tint = if (uiState.settings.adBlockEnabled && !isCurrentWhitelisted) {
                                    ShieldEmerald
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = "${uiState.pageBlockedCount}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = SlateInk
                            )
                        }
                    }
                }
            }
        }

        // NexusToons On-Screen Image OCR & Synchronized Voice Narration (Top-Right Glass Mic)
        if (showOverlays && !uiState.isZapperModeActive) {
            NexusReaderOverlay(
                ocrState = ocrState,
                speechRate = uiState.settings.narrationSpeechRate,
                autoScrollEnabled = uiState.settings.autoScrollWithNarration,
                aiTranslateEnabled = uiState.settings.aiOcrTranslateEnabled,
                controlsVisible = uiState.controlsVisible,
                isImmersiveFullscreen = uiState.isImmersiveFullscreen,
                onToggleNarration = { viewModel.toggleNexusNarration(webViewRef) },
                onSpeechRateChange = { viewModel.setNarrationSpeechRate(it) },
                onAutoScrollChange = { viewModel.setAutoScrollWithNarration(it) },
                onAiTranslateChange = { viewModel.setAiOcrTranslateEnabled(it) },
                onToggleLiveOverlay = { viewModel.nexusNarrator.toggleLiveOverlay() },
                onToggleMangaRtl = { viewModel.nexusNarrator.toggleMangaRtlOrder() },
                onToggleNeuralVoice = { viewModel.nexusNarrator.toggleNeuralVoice() },
                onDismissAiError = { viewModel.nexusNarrator.dismissAiError() },
                onOverlayExclusionChanged = viewModel.nexusNarrator::updateOverlayExclusionRect,
                modifier = Modifier.zIndex(25f)
            )
        }
    }

    WindowsTabSwitcherOverlay(
        visible = showOverlays && uiState.isTabManagerOpen,
        tabs = uiState.tabs,
        activeTabId = uiState.activeTabId,
        onSelectTab = { viewModel.switchToTab(it) },
        onCloseTab = { viewModel.closeTab(it) },
        onNewTab = { viewModel.openNewTabLauncher() },
        onDismiss = { viewModel.closeTabManager() }
    )
}

@Composable
private fun FrostedGlassSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        shape = shape,
        color = Color.Transparent,
        shadowElevation = 10.dp,
        modifier = modifier
            .clip(shape)
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(GlassLightTop, GlassLightBottom)
                ),
                shape = shape
            )
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    colors = listOf(GlassBorderHighlight, GlassBorderTint)
                ),
                shape = shape
            )
    ) {
        content()
    }
}
