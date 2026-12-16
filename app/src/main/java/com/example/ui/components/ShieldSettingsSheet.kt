package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Cached
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material.icons.filled.OpenInNewOff
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.RemoveModerator
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.adblock.AdBlockEngine
import com.example.ui.BrowserUiState
import com.example.ui.BrowserViewModel
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.ThreatCoral
import com.example.util.ShortcutHelper

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShieldSettingsSheet(
    uiState: BrowserUiState,
    viewModel: BrowserViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val ocrState by viewModel.nexusOcrState.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currentHost = remember(uiState.currentUrl) {
        AdBlockEngine.extractHost(uiState.currentUrl)
    }
    val isCurrentWhitelisted = remember(currentHost, uiState.settings.whitelistedDomains) {
        currentHost.isNotBlank() &&
            AdBlockEngine.isHostInDomainSet(currentHost, uiState.settings.whitelistedDomains)
    }
    val zappedCountForSite = remember(currentHost, uiState.settings.zappedRules) {
        uiState.settings.zappedSelectorsForHost(currentHost).size
    }
    var customDomainInput by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    if (uiState.settings.adBlockEnabled && !isCurrentWhitelisted) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (uiState.settings.adBlockEnabled && !isCurrentWhitelisted) {
                                    Icons.Filled.Shield
                                } else {
                                    Icons.Outlined.RemoveModerator
                                },
                                contentDescription = "Status do escudo",
                                tint = if (uiState.settings.adBlockEnabled && !isCurrentWhitelisted) {
                                    ShieldEmerald
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        Column {
                            Text(
                                text = "Escudo Anti-Anúncios",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = when {
                                    !uiState.settings.adBlockEnabled -> "Proteção global desativada"
                                    isCurrentWhitelisted -> "Pausado para $currentHost"
                                    else -> "Bloqueio máximo ativo (inclui YouTube)"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Switch(
                        checked = uiState.settings.adBlockEnabled,
                        onCheckedChange = { viewModel.setAdBlockEnabled(it) },
                        modifier = Modifier.testTag("global_adblock_switch")
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatBadgeCard(
                        label = "Nesta página",
                        value = uiState.pageBlockedCount.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    StatBadgeCard(
                        label = "Nesta sessão",
                        value = uiState.sessionBlockedCount.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    StatBadgeCard(
                        label = "Total geral",
                        value = uiState.settings.totalAdsBlockedAllTime.toString(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Quick Page Tools when browsing a site: Zapper + Pin Shortcut
            if (uiState.isBrowserActive && uiState.currentUrl.isNotBlank()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { viewModel.toggleZapperMode() },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("activate_zapper_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoFixHigh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Ocultar Item", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = {
                                ShortcutHelper.pinWebsiteToHomeScreen(
                                    context = context,
                                    title = uiState.pageTitle,
                                    url = uiState.currentUrl
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pin_shortcut_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.InstallMobile,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Fixar na Tela", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                if (zappedCountForSite > 0) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "$zappedCountForSite elementos ocultados manualmente neste site",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { viewModel.clearZappedElementsForCurrentSite() }) {
                                Text("Restaurar")
                            }
                        }
                    }
                }
            }

            if (currentHost.isNotBlank()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentHost,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isCurrentWhitelisted) {
                                        "Site na lista de exceções"
                                    } else {
                                        "Anúncios e scripts bloqueados neste site"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = !isCurrentWhitelisted,
                                onCheckedChange = { viewModel.toggleWhitelistForCurrentSite() },
                                modifier = Modifier.testTag("whitelist_site_switch")
                            )
                        }
                    }
                }
            }

            item {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShieldToggleRow(
                        icon = Icons.Filled.LayersClear,
                        title = "Filtro cosmético, YouTube & YT Music",
                        subtitle = "Remove banners, sobreposições e acelera/pula anúncios de vídeo",
                        checked = uiState.settings.cosmeticFilterEnabled,
                        onCheckedChange = { viewModel.setCosmeticFilterEnabled(it) },
                        testTag = "cosmetic_filter_switch"
                    )
                    ShieldToggleRow(
                        icon = Icons.Filled.Cookie,
                        title = "Bloquear avisos de cookies e anti-adblock",
                        subtitle = "Oculta janelas de consentimento e telas pedindo para desligar o escudo",
                        checked = uiState.settings.blockCookiesAndAntiAdblock,
                        onCheckedChange = { viewModel.setBlockCookiesAndAntiAdblock(it) },
                        testTag = "cookies_anti_adblock_switch"
                    )
                    ShieldToggleRow(
                        icon = Icons.Filled.OpenInNewOff,
                        title = "Bloquear pop-ups e redirecionamentos",
                        subtitle = "Impede abertura de janelas ocultas e redirecionamentos invasivos",
                        checked = uiState.settings.popupBlockEnabled,
                        onCheckedChange = { viewModel.setPopupBlockEnabled(it) },
                        testTag = "popup_block_switch"
                    )
                    ShieldToggleRow(
                        icon = Icons.Filled.Fullscreen,
                        title = "Ocultar botões ao rolar ou ficar inativo",
                        subtitle = "Controles estilo vidro aparecem ao subir e somem ao descer",
                        checked = uiState.settings.autoHideToolbar,
                        onCheckedChange = { viewModel.setAutoHideToolbar(it) },
                        testTag = "auto_hide_toolbar_switch"
                    )
                    ShieldToggleRow(
                        icon = Icons.Filled.DesktopWindows,
                        title = "Versão para computador",
                        subtitle = "Solicita o layout completo de desktop para o site atual",
                        checked = uiState.settings.desktopMode,
                        onCheckedChange = { viewModel.setDesktopMode(it) },
                        testTag = "desktop_mode_switch"
                    )
                    ShieldToggleRow(
                        icon = Icons.Filled.VisibilityOff,
                        title = "Modo Anônimo",
                        subtitle = "Não salva histórico, cookies ou dados de formulário",
                        checked = uiState.settings.isIncognitoEnabled,
                        onCheckedChange = { viewModel.setIncognitoMode(it) },
                        testTag = "shield_incognito_switch"
                    )
                    ShieldToggleRow(
                        icon = Icons.Filled.RecordVoiceOver,
                        title = "Leitor OCR + Narração em voz",
                        subtitle = "Lê imagens com IA e traduz EN/JA/KO/ZH para português no NexusToons ou em qualquer página",
                        checked = ocrState.isReaderAvailable,
                        onCheckedChange = { enabled ->
                            viewModel.nexusNarrator.setManualOverride(enabled, null)
                        },
                        testTag = "shield_ocr_reader_switch"
                    )
                    ShieldToggleRow(
                        icon = Icons.Filled.Translate,
                        title = "OCR IA com tradução em tempo real",
                        subtitle = "Reconhece escrita artística/manuscrita e traduz inglês, japonês, coreano e mandarim para PT-BR",
                        checked = uiState.settings.aiOcrTranslateEnabled,
                        onCheckedChange = { viewModel.setAiOcrTranslateEnabled(it) },
                        testTag = "shield_ai_translate_switch"
                    )
                    ShieldToggleRow(
                        icon = Icons.Filled.Cached,
                        title = "Cache inteligente e modo offline",
                        subtitle = "Acelera páginas, imagens e leitura usando cache local (${uiState.cacheSizeLabel})",
                        checked = uiState.settings.smartCacheEnabled,
                        onCheckedChange = { viewModel.setSmartCacheEnabled(it) },
                        testTag = "smart_cache_switch"
                    )
                    OutlinedButton(
                        onClick = {
                            viewModel.clearAppCache(null)
                            Toast.makeText(
                                context,
                                "Cache de páginas e imagens limpo!",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clear_cache_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Limpar cache (${uiState.cacheSizeLabel})")
                    }
                }
            }

            item {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Bloquear domínio manualmente",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = customDomainInput,
                            onValueChange = { customDomainInput = it },
                            placeholder = { Text("ex: ads.exemplo.com") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("add_custom_domain_input"),
                            shape = RoundedCornerShape(14.dp)
                        )
                        FilledTonalButton(
                            onClick = {
                                if (customDomainInput.isNotBlank()) {
                                    viewModel.addCustomBlockedDomain(customDomainInput)
                                    customDomainInput = ""
                                }
                            },
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("add_custom_domain_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Adicionar domínio")
                        }
                    }

                    if (uiState.settings.customBlockedDomains.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            uiState.settings.customBlockedDomains.sorted().forEach { domain ->
                                InputChip(
                                    selected = true,
                                    onClick = { viewModel.removeCustomBlockedDomain(domain) },
                                    label = { Text(domain, style = MaterialTheme.typography.labelMedium) },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Remover $domain",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (uiState.recentBlockedLogs.isNotEmpty()) {
                item {
                    Text(
                        text = "Bloqueios recentes em tempo real",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                items(
                    items = uiState.recentBlockedLogs.take(15),
                    key = { "${it.timestampMs}-${it.url.hashCode()}" }
                ) { log ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Block,
                                contentDescription = null,
                                tint = ThreatCoral,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = log.host,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = log.reason,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun StatBadgeCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ShieldToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
