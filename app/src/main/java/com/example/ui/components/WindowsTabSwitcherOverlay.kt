package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Web
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.example.adblock.UrlHelper
import com.example.ui.BrowserTab
import com.example.ui.theme.BabyBlueDeep
import com.example.ui.theme.BabyBlueIce
import com.example.ui.theme.BabyBluePale
import com.example.ui.theme.BabyBluePrimary
import com.example.ui.theme.BabyBlueSoft
import com.example.ui.theme.GlassBorderHighlight
import com.example.ui.theme.GlassBorderTint
import com.example.ui.theme.PureWhite
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.SlateInk
import com.example.ui.theme.SlateInkMuted
import kotlinx.coroutines.delay

@Composable
fun WindowsTabSwitcherOverlay(
    visible: Boolean,
    tabs: List<BrowserTab>,
    activeTabId: String?,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)) + scaleIn(
            initialScale = 0.92f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        ),
        exit = fadeOut(tween(180)) + scaleOut(
            targetScale = 0.94f,
            animationSpec = tween(180)
        )
    ) {
        BackHandler(enabled = true) {
            onDismiss()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            PureWhite.copy(alpha = 0.90f),
                            BabyBlueIce.copy(alpha = 0.94f),
                            BabyBluePale.copy(alpha = 0.95f)
                        )
                    )
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .padding(horizontal = 18.dp, vertical = 14.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Windows Task View Style Header
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = PureWhite.copy(alpha = 0.85f),
                    shadowElevation = 8.dp,
                    border = BorderStroke(
                        1.2.dp,
                        Brush.linearGradient(listOf(GlassBorderHighlight, GlassBorderTint))
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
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
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        Brush.linearGradient(listOf(BabyBluePrimary, BabyBlueDeep))
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${tabs.size}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = PureWhite
                                )
                            }
                            Column {
                                Text(
                                    text = "Abas Abertas",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = SlateInk
                                )
                                Text(
                                    text = "Toque em uma janela para alternar",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SlateInkMuted
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Button(
                                onClick = onNewTab,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BabyBlueDeep,
                                    contentColor = PureWhite
                                ),
                                modifier = Modifier
                                    .height(40.dp)
                                    .testTag("new_tab_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = "Nova aba",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Nova Aba", style = MaterialTheme.typography.labelLarge)
                            }

                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("close_tab_switcher_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Fechar visão de abas",
                                    tint = SlateInk
                                )
                            }
                        }
                    }
                }

                if (tabs.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Web,
                                contentDescription = null,
                                tint = BabyBlueDeep.copy(alpha = 0.6f),
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = "Nenhuma aba aberta no momento",
                                style = MaterialTheme.typography.titleMedium,
                                color = SlateInkMuted
                            )
                            Button(
                                onClick = onNewTab,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BabyBlueDeep,
                                    contentColor = PureWhite
                                )
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Abrir Nova Aba")
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 160.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(bottom = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        itemsIndexed(
                            items = tabs,
                            key = { _, tab -> tab.id }
                        ) { index, tab ->
                            WindowsTabPreviewCard(
                                tab = tab,
                                index = index,
                                isActive = tab.id == activeTabId,
                                onSelect = { onSelectTab(tab.id) },
                                onClose = { onCloseTab(tab.id) }
                            )
                        }
                    }
                }

                // Bottom ergonomic '+' floating bar (Windows / Edge style quick action)
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        onClick = onNewTab,
                        shape = CircleShape,
                        color = BabyBlueDeep,
                        shadowElevation = 10.dp,
                        border = BorderStroke(1.5.dp, PureWhite.copy(alpha = 0.85f)),
                        modifier = Modifier
                            .size(56.dp)
                            .testTag("floating_plus_new_tab_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Abrir nova aba",
                                tint = PureWhite,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WindowsTabPreviewCard(
    tab: BrowserTab,
    index: Int,
    isActive: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit
) {
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(tab.id) {
        delay((index * 35L).coerceAtMost(210L))
        revealed = true
    }

    val cardScale by animateFloatAsState(
        targetValue = when {
            !revealed -> 0.84f
            isActive -> 1.02f
            else -> 0.98f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "windows_card_scale"
    )
    val cardAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(200),
        label = "windows_card_alpha"
    )

    val host = remember(tab.currentUrl) { UrlHelper.displayHostOrUrl(tab.currentUrl) }

    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent,
        shadowElevation = if (isActive) 12.dp else 5.dp,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.86f)
            .graphicsLayer {
                scaleX = cardScale
                scaleY = cardScale
                alpha = cardAlpha
                translationY = if (revealed) 0f else 28f
            }
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.verticalGradient(
                    if (isActive) {
                        listOf(PureWhite, BabyBlueIce, BabyBluePale)
                    } else {
                        listOf(PureWhite.copy(alpha = 0.94f), BabyBlueIce.copy(alpha = 0.92f))
                    }
                )
            )
            .border(
                width = if (isActive) 2.2.dp else 1.1.dp,
                color = if (isActive) BabyBlueDeep else BabyBlueSoft,
                shape = RoundedCornerShape(18.dp)
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Windows-style Window Title Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isActive) BabyBluePale.copy(alpha = 0.95f) else BabyBlueIce
                    )
                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SubcomposeAsyncImage(
                    model = UrlHelper.faviconUrl(tab.currentUrl),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(16.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    error = {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(BabyBlueDeep),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = (host.firstOrNull() ?: 'W').uppercaseChar().toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = PureWhite
                            )
                        }
                    }
                )

                Text(
                    text = tab.title.ifBlank { host },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                    color = SlateInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Surface(
                    onClick = onClose,
                    shape = CircleShape,
                    color = PureWhite.copy(alpha = 0.85f),
                    modifier = Modifier
                        .size(26.dp)
                        .testTag("close_tab_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Fechar aba",
                            tint = SlateInk,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            if (tab.isLoading && tab.loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { tab.loadProgress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = BabyBlueDeep,
                    trackColor = BabyBluePale
                )
            }

            // Miniature Window Content Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = PureWhite,
                        shadowElevation = 4.dp,
                        border = BorderStroke(1.dp, BabyBlueSoft),
                        modifier = Modifier.size(54.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            SubcomposeAsyncImage(
                                model = UrlHelper.faviconUrl(tab.currentUrl),
                                contentDescription = tab.title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                error = {
                                    Text(
                                        text = (host.firstOrNull() ?: 'W').uppercaseChar().toString(),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = BabyBlueDeep,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            )
                        }
                    }

                    Text(
                        text = host,
                        style = MaterialTheme.typography.labelMedium,
                        color = SlateInkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Surface(
                        shape = CircleShape,
                        color = PureWhite.copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, ShieldEmerald.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                tint = ShieldEmerald,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "${tab.pageBlockedCount} bloq.",
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateInk
                            )
                        }
                    }
                }
            }
        }
    }
}
