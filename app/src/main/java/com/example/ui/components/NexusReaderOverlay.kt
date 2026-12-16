package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.core.tween
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ocr.NexusOcrUiState
import com.example.ui.theme.BabyBlueDeep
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
import com.example.ui.theme.ThreatCoral
import kotlin.math.abs

@Composable
fun NexusReaderOverlay(
    ocrState: NexusOcrUiState,
    speechRate: Float,
    autoScrollEnabled: Boolean,
    aiTranslateEnabled: Boolean,
    controlsVisible: Boolean,
    isImmersiveFullscreen: Boolean,
    onToggleNarration: () -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onAutoScrollChange: (Boolean) -> Unit,
    onAiTranslateChange: (Boolean) -> Unit,
    onToggleLiveOverlay: () -> Unit,
    onToggleMangaRtl: () -> Unit = {},
    onToggleNeuralVoice: () -> Unit = {},
    onDismissAiError: () -> Unit,
    onOverlayExclusionChanged: (String, android.graphics.Rect?) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    if (!ocrState.isReaderAvailable) return

    var showOptionsPopover by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            onOverlayExclusionChanged("ocr_top_right_controls", null)
            onOverlayExclusionChanged("ocr_options_popover", null)
            onOverlayExclusionChanged("ocr_ai_error_pill", null)
            onOverlayExclusionChanged("ocr_caption_pill", null)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Highlight detected OCR speech bubbles inside the comic images (hidden while scanning next frame)
        if (ocrState.showLiveOverlay && !ocrState.isScanning && ocrState.segments.isNotEmpty()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                ocrState.segments.forEachIndexed { idx, seg ->
                    val isActive = ocrState.isNarrating && idx == ocrState.activeSegmentIndex
                    if (!ocrState.isNarrating || isActive) {
                        val left = (seg.leftFraction * size.width - 6f).coerceAtLeast(0f)
                        val top = (seg.topFraction * size.height - 6f).coerceAtLeast(0f)
                        val right = (seg.rightFraction * size.width + 6f).coerceAtMost(size.width)
                        val bottom = (seg.bottomFraction * size.height + 6f).coerceAtMost(size.height)
                        val boxW = (right - left).coerceAtLeast(20f)
                        val boxH = (bottom - top).coerceAtLeast(20f)
                        drawRoundRect(
                            color = if (isActive) {
                                BabyBluePrimary.copy(alpha = 0.18f)
                            } else {
                                BabyBluePrimary.copy(alpha = 0.05f)
                            },
                            topLeft = Offset(left, top),
                            size = Size(boxW, boxH),
                            cornerRadius = CornerRadius(16f, 16f)
                        )
                        drawRoundRect(
                            color = if (isActive) {
                                BabyBlueDeep.copy(alpha = 0.88f)
                            } else {
                                BabyBluePrimary.copy(alpha = 0.30f)
                            },
                            topLeft = Offset(left, top),
                            size = Size(boxW, boxH),
                            cornerRadius = CornerRadius(16f, 16f),
                            style = Stroke(width = if (isActive) 4.5f else 2f)
                        )
                    }
                }
            }
        }

        // Top-Right Frosted Glass Microphone Button (no text label, matches browser glass style)
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .then(
                    if (isImmersiveFullscreen) Modifier else Modifier.statusBarsPadding()
                )
                .padding(
                    top = if (controlsVisible) 82.dp else 14.dp,
                    end = 14.dp
                )
        ) {
            Surface(
                onClick = onToggleNarration,
                shape = CircleShape,
                color = if (ocrState.isNarrating) {
                    PureWhite.copy(alpha = 0.82f)
                } else {
                    PureWhite.copy(alpha = 0.44f)
                },
                shadowElevation = 6.dp,
                border = BorderStroke(
                    width = if (ocrState.isNarrating) 1.8.dp else 1.2.dp,
                    brush = Brush.linearGradient(
                        if (ocrState.isNarrating) {
                            listOf(ShieldEmerald, BabyBlueDeep)
                        } else {
                            listOf(PureWhite.copy(alpha = 0.88f), BabyBluePrimary.copy(alpha = 0.55f))
                        }
                    )
                ),
                modifier = Modifier
                    .size(48.dp)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            val b = coords.boundsInWindow()
                            onOverlayExclusionChanged(
                                "ocr_top_right_controls",
                                android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
                            )
                        }
                    }
                    .testTag("nexus_narrate_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (ocrState.isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(38.dp),
                            color = BabyBlueDeep.copy(alpha = 0.75f),
                            strokeWidth = 2.dp
                        )
                    }
                    Icon(
                        imageVector = if (ocrState.isNarrating) {
                            Icons.Filled.Pause
                        } else {
                            Icons.Filled.Mic
                        },
                        contentDescription = if (ocrState.isNarrating) {
                            "Pausar narração por voz"
                        } else {
                            "Narrar imagens da tela"
                        },
                        tint = if (ocrState.isNarrating) ShieldEmerald else BabyBlueDeep,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Compact frosted settings button appears below mic only while narrating
            AnimatedVisibility(
                visible = ocrState.isNarrating || showOptionsPopover,
                enter = fadeIn() + scaleIn(initialScale = 0.8f),
                exit = fadeOut() + scaleOut(targetScale = 0.8f)
            ) {
                Surface(
                    onClick = { showOptionsPopover = !showOptionsPopover },
                    shape = CircleShape,
                    color = PureWhite.copy(alpha = 0.62f),
                    shadowElevation = 4.dp,
                    border = BorderStroke(
                        1.dp,
                        Brush.linearGradient(
                            listOf(PureWhite.copy(alpha = 0.88f), BabyBluePrimary.copy(alpha = 0.5f))
                        )
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("nexus_ocr_options_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Speed,
                            contentDescription = "Ajustes da narração",
                            tint = BabyBlueDeep,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = showOptionsPopover,
                enter = fadeIn() + slideInVertically { -it / 3 },
                exit = fadeOut() + slideOutVertically { -it / 3 }
            ) {
                DisposableEffect(Unit) {
                    onDispose { onOverlayExclusionChanged("ocr_options_popover", null) }
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Transparent,
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .widthIn(max = 280.dp)
                        .onGloballyPositioned { coords ->
                            if (coords.isAttached) {
                                val b = coords.boundsInWindow()
                                onOverlayExclusionChanged(
                                    "ocr_options_popover",
                                    android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
                                )
                            }
                        }
                        .clip(RoundedCornerShape(20.dp))
                        .background(Brush.verticalGradient(listOf(GlassLightTop, GlassLightBottom)))
                        .border(
                            width = 1.2.dp,
                            brush = Brush.linearGradient(listOf(GlassBorderHighlight, GlassBorderTint)),
                            shape = RoundedCornerShape(20.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Narração das imagens",
                            style = MaterialTheme.typography.labelLarge,
                            color = SlateInk
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(1.0f, 1.25f, 1.5f).forEach { speed ->
                                val selected = abs(speechRate - speed) < 0.08f
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSpeechRateChange(speed) },
                                    label = { Text("${speed}x", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SwapVert,
                                    contentDescription = null,
                                    tint = BabyBlueDeep,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Rolar tela automático",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SlateInk
                                )
                            }
                            Switch(
                                checked = autoScrollEnabled,
                                onCheckedChange = onAutoScrollChange
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Visibility,
                                    contentDescription = null,
                                    tint = BabyBlueDeep,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Destacar balão lido",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SlateInk
                                )
                            }
                            Switch(
                                checked = ocrState.showLiveOverlay,
                                onCheckedChange = { onToggleLiveOverlay() }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Translate,
                                    contentDescription = null,
                                    tint = BabyBlueDeep,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "IA EN/JA/KO/ZH → PT",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SlateInk
                                )
                            }
                            Switch(
                                checked = aiTranslateEnabled,
                                onCheckedChange = onAiTranslateChange,
                                modifier = Modifier.testTag("overlay_ai_translate_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SwapHoriz,
                                    contentDescription = null,
                                    tint = BabyBlueDeep,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Ordem mangá (dir. → esq.)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SlateInk
                                )
                            }
                            Switch(
                                checked = ocrState.mangaRtlOrder,
                                onCheckedChange = { onToggleMangaRtl() },
                                modifier = Modifier.testTag("overlay_manga_rtl_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = if (ocrState.isNeuralVoiceReady) ShieldEmerald else BabyBlueDeep,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Voz neural (Piper pt-BR)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SlateInk
                                )
                            }
                            Switch(
                                checked = ocrState.useOfflineNeuralVoice,
                                onCheckedChange = { onToggleNeuralVoice() },
                                modifier = Modifier.testTag("overlay_neural_voice_switch")
                            )
                        }
                    }
                }
            }
        }

        // Transparent AI notice pill when Vision translation fails or falls back
        AnimatedVisibility(
            visible = !ocrState.aiErrorMessage.isNullOrBlank() &&
                (!ocrState.isNarrating || ocrState.currentCaption.isBlank()),
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(70)),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(
                    start = 14.dp,
                    end = 84.dp,
                    bottom = if (controlsVisible) 92.dp else 18.dp
                )
        ) {
            DisposableEffect(Unit) {
                onDispose { onOverlayExclusionChanged("ocr_ai_error_pill", null) }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = PureWhite.copy(alpha = 0.94f),
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, ThreatCoral.copy(alpha = 0.65f)),
                modifier = Modifier
                    .widthIn(max = 330.dp)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            val b = coords.boundsInWindow()
                            onOverlayExclusionChanged(
                                "ocr_ai_error_pill",
                                android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
                            )
                        }
                    }
                    .testTag("nexus_ai_error_pill")
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = ThreatCoral,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = ocrState.aiErrorMessage.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = SlateInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismissAiError) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Fechar aviso",
                            tint = SlateInkMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Subtle live caption pill at bottom-start while narrating
        AnimatedVisibility(
            visible = ocrState.isNarrating && ocrState.currentCaption.isNotBlank(),
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(70)),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(
                    start = 14.dp,
                    end = 84.dp,
                    bottom = if (controlsVisible) 92.dp else 18.dp
                )
        ) {
            DisposableEffect(Unit) {
                onDispose { onOverlayExclusionChanged("ocr_caption_pill", null) }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = PureWhite.copy(alpha = 0.88f),
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, BabyBlueSoft),
                modifier = Modifier
                    .widthIn(max = 340.dp)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            val b = coords.boundsInWindow()
                            onOverlayExclusionChanged(
                                "ocr_caption_pill",
                                android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
                            )
                        }
                    }
                    .testTag("nexus_live_caption_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = ShieldEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (ocrState.detectedLanguageLabel.isNotBlank()) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = BabyBlueSoft.copy(alpha = 0.7f)
                                ) {
                                    Text(
                                        text = ocrState.detectedLanguageLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = BabyBlueDeep,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                                if (ocrState.activeWritingStyleLabel.isNotBlank() &&
                                    ocrState.activeWritingStyleLabel != "Balão"
                                ) {
                                    Text(
                                        text = ocrState.activeWritingStyleLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SlateInkMuted
                                    )
                                }
                            }
                        }
                        Text(
                            text = ocrState.currentCaption,
                            style = MaterialTheme.typography.labelMedium,
                            color = SlateInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (ocrState.activeOriginalText.isNotBlank()) {
                            Text(
                                text = ocrState.activeOriginalText,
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
