package com.example.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognizer
import kotlinx.coroutines.tasks.await
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Two-stage per-bubble OCR processor:
 * 1) Discovers candidate text/bubble regions from both Stage-1 full-screen ML Kit blocks
 *    and fast visual connected-component bubble detection (including dark narration boxes).
 * 2) Crops each bubble individually with quiet-zone padding, 2x upscaling, contrast boost,
 *    and automatic inversion for dark boxes, then re-runs ML Kit per bubble and normalizes
 *    ALL-CAPS comic typography for natural Portuguese TTS narration.
 */
object ComicBubbleOcrProcessor {

    private data class BubbleCandidate(
        val rect: Rect,
        val stage1Text: String,
        val preferInvert: Boolean
    )

    suspend fun recognizeByBubble(
        bitmap: Bitmap,
        recognizer: TextRecognizer,
        imageBounds: List<ImageRectFraction>,
        exclusionRects: List<ImageRectFraction>,
        mangaRtlOrder: Boolean,
        onnxDetector: OnnxComicBubbleDetector? = null
    ): List<OcrTextSegment> {
        val bmpW = bitmap.width.coerceAtLeast(1)
        val bmpH = bitmap.height.coerceAtLeast(1)

        // Layer 2: ONNX RT-DETR-v2 comic bubble & free-text detector
        val onnxDetections = onnxDetector?.detectBubbles(bitmap, imageBounds, exclusionRects).orEmpty()

        val allCandidates = mutableListOf<BubbleCandidate>()
        for (det in onnxDetections) {
            allCandidates.add(
                BubbleCandidate(
                    rect = det.rect,
                    stage1Text = "",
                    preferInvert = false
                )
            )
        }

        // Fallback / supplement with Stage-1 full-screen ML Kit blocks for any region RT-DETR missed
        val stage1Text: Text = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
        val stage1Candidates = mutableListOf<BubbleCandidate>()
        for (block in stage1Text.textBlocks) {
            val box = block.boundingBox ?: continue
            val rawLines = if (block.lines.isNotEmpty()) {
                block.lines.map { it.text }
            } else {
                block.text.split("\n")
            }
            val stripped = NexusOcrNarrator.stripIgnoredWatermarks(rawLines)
            val cleaned = NexusOcrNarrator.cleanOcrText(stripped)
            if (cleaned.isBlank() ||
                NexusOcrNarrator.shouldIgnoreWatermarkOrCredit(cleaned) ||
                NexusOcrNarrator.isAppUiChromeText(cleaned)
            ) {
                continue
            }

            val leftFrac = (box.left.toFloat() / bmpW).coerceIn(0f, 1f)
            val topFrac = (box.top.toFloat() / bmpH).coerceIn(0f, 1f)
            val rightFrac = (box.right.toFloat() / bmpW).coerceIn(0f, 1f)
            val bottomFrac = (box.bottom.toFloat() / bmpH).coerceIn(0f, 1f)

            if ((rightFrac - leftFrac) < 0.022f && (bottomFrac - topFrac) < 0.016f) continue
            if (NexusOcrNarrator.isBoxOverlappingAnyExclusion(leftFrac, topFrac, rightFrac, bottomFrac, exclusionRects)) {
                continue
            }
            if (imageBounds.isNotEmpty() && !NexusOcrNarrator.isBoxInsideOrNearAnyImage(leftFrac, topFrac, rightFrac, bottomFrac, imageBounds)) {
                continue
            }

            stage1Candidates.add(
                BubbleCandidate(
                    rect = Rect(box),
                    stage1Text = cleaned,
                    preferInvert = false
                )
            )
        }

        val mergedStage1 = mergeNearbyCandidates(stage1Candidates, bmpW, bmpH)
        for (cand in mergedStage1) {
            val matchedOnnxIdx = allCandidates.indexOfFirst { existing ->
                rectOverlapRatio(existing.rect, cand.rect) >= 0.35f
            }
            if (matchedOnnxIdx >= 0) {
                // Attach Stage-1 fallback text to matching ONNX box
                val existing = allCandidates[matchedOnnxIdx]
                allCandidates[matchedOnnxIdx] = existing.copy(
                    stage1Text = NexusOcrNarrator.cleanOcrText("${existing.stage1Text} ${cand.stage1Text}")
                )
            } else if (onnxDetections.isEmpty() || allCandidates.size < 14) {
                allCandidates.add(cand)
            }
        }

        // Add any dark narration boxes detected visually that neither RT-DETR nor Stage-1 found
        val darkBoxes = detectDarkNarrationBoxes(bitmap, imageBounds, exclusionRects)
        for (darkBox in darkBoxes) {
            val alreadyCovered = allCandidates.any { existing ->
                rectOverlapRatio(existing.rect, darkBox) >= 0.35f
            }
            if (!alreadyCovered && allCandidates.size < 14) {
                allCandidates.add(
                    BubbleCandidate(
                        rect = darkBox,
                        stage1Text = "",
                        preferInvert = true
                    )
                )
            }
        }

        val refinedSegments = mutableListOf<OcrTextSegment>()
        for (candidate in allCandidates.take(14)) {
            val cropRect = padRect(candidate.rect, bmpW, bmpH, padPxX = (bmpW * 0.020f).toInt().coerceIn(12, 30), padPxY = (bmpH * 0.014f).toInt().coerceIn(12, 30))
            val stage2Text = recognizeSingleBubbleCrop(
                source = bitmap,
                cropRect = cropRect,
                recognizer = recognizer,
                forceInvert = candidate.preferInvert
            )

            val chosenRaw = pickBetterOcrText(stage1 = candidate.stage1Text, stage2 = stage2Text)
            val watermarkStripped = NexusOcrNarrator.stripIgnoredWatermarks(chosenRaw.split("\n"))
            val normalizedSpeech = normalizeComicSpeechText(watermarkStripped)

            if (!NexusOcrNarrator.isReadableDialogue(normalizedSpeech) ||
                NexusOcrNarrator.shouldIgnoreWatermarkOrCredit(normalizedSpeech) ||
                NexusOcrNarrator.isAppUiChromeText(normalizedSpeech)
            ) {
                continue
            }

            val key = NexusOcrNarrator.normalizeDedupeKey(normalizedSpeech)
            if (key == "ocractivo" || key == "narrar" || key == "pausar" || key.startsWith("narrando")) {
                continue
            }

            refinedSegments.add(
                OcrTextSegment(
                    text = normalizedSpeech,
                    originalText = normalizedSpeech,
                    normalizedKey = key,
                    leftFraction = (candidate.rect.left.toFloat() / bmpW).coerceIn(0f, 1f),
                    topFraction = (candidate.rect.top.toFloat() / bmpH).coerceIn(0f, 1f),
                    rightFraction = (candidate.rect.right.toFloat() / bmpW).coerceIn(0f, 1f),
                    bottomFraction = (candidate.rect.bottom.toFloat() / bmpH).coerceIn(0f, 1f)
                )
            )
        }

        val mergedFinal = NexusOcrNarrator.mergeAdjacentBubbleSegments(refinedSegments)
            .filterNot { seg ->
                NexusOcrNarrator.shouldIgnoreWatermarkOrCredit(seg.text) ||
                    NexusOcrNarrator.isAppUiChromeText(seg.text) ||
                    !NexusOcrNarrator.isReadableDialogue(seg.text)
            }

        return sortReadingOrder(mergedFinal, mangaRtlOrder)
    }

    private suspend fun recognizeSingleBubbleCrop(
        source: Bitmap,
        cropRect: Rect,
        recognizer: TextRecognizer,
        forceInvert: Boolean
    ): String {
        val cropW = cropRect.width()
        val cropH = cropRect.height()
        if (cropW < 18 || cropH < 14) return ""

        var rawCrop: Bitmap? = null
        var enhanced: Bitmap? = null
        return try {
            rawCrop = Bitmap.createBitmap(source, cropRect.left, cropRect.top, cropW, cropH)
            val shouldInvert = forceInvert || isDarkBackgroundCrop(rawCrop)
            enhanced = buildUpscaledContrastBubbleBitmap(rawCrop, invertColors = shouldInvert)
            val result = recognizer.process(InputImage.fromBitmap(enhanced, 0)).await()
            val lines = result.textBlocks.flatMap { block ->
                if (block.lines.isNotEmpty()) block.lines.map { it.text } else block.text.split("\n")
            }
            NexusOcrNarrator.cleanOcrText(NexusOcrNarrator.stripIgnoredWatermarks(lines))
        } catch (_: Exception) {
            ""
        } finally {
            enhanced?.let { if (it !== rawCrop && !it.isRecycled) it.recycle() }
            rawCrop?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    private fun buildUpscaledContrastBubbleBitmap(
        crop: Bitmap,
        invertColors: Boolean
    ): Bitmap {
        val maxDim = 920f
        val baseScale = 2.1f
        val scale = min(
            baseScale,
            min(maxDim / crop.width.coerceAtLeast(1), maxDim / crop.height.coerceAtLeast(1))
        ).coerceAtLeast(1.0f)

        val targetW = (crop.width * scale).toInt().coerceAtLeast(1)
        val targetH = (crop.height * scale).toInt().coerceAtLeast(1)
        val quietPad = 24

        val out = Bitmap.createBitmap(
            targetW + quietPad * 2,
            targetH + quietPad * 2,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val cm = ColorMatrix().apply {
            setSaturation(0f)
        }
        val contrast = 1.38f
        val translate = (-0.5f * contrast + 0.5f) * 255f
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(contrastMatrix)

        if (invertColors) {
            cm.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        val dst = Rect(quietPad, quietPad, quietPad + targetW, quietPad + targetH)
        canvas.drawBitmap(crop, null, dst, paint)
        return out
    }

    private fun isDarkBackgroundCrop(crop: Bitmap): Boolean {
        val w = crop.width
        val h = crop.height
        if (w < 8 || h < 8) return false
        var sum = 0L
        var count = 0
        val stepX = max(1, w / 16)
        val stepY = max(1, h / 12)
        // Sample border ring pixels to see if the bubble/box background is dark
        for (x in 0 until w step stepX) {
            sum += pixelLuminance(crop.getPixel(x, 1))
            sum += pixelLuminance(crop.getPixel(x, h - 2))
            count += 2
        }
        for (y in 0 until h step stepY) {
            sum += pixelLuminance(crop.getPixel(1, y))
            sum += pixelLuminance(crop.getPixel(w - 2, y))
            count += 2
        }
        if (count == 0) return false
        return (sum / count) < 95L
    }

    private fun detectDarkNarrationBoxes(
        bitmap: Bitmap,
        imageBounds: List<ImageRectFraction>,
        exclusionRects: List<ImageRectFraction>
    ): List<Rect> {
        val gridW = 120
        val gridH = ((bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1)) * gridW)
            .toInt()
            .coerceIn(80, 260)
        val thumb = Bitmap.createScaledBitmap(bitmap, gridW, gridH, true)
        return try {
            val pixels = IntArray(gridW * gridH)
            thumb.getPixels(pixels, 0, gridW, 0, 0, gridW, gridH)
            val isDark = BooleanArray(gridW * gridH)
            for (i in pixels.indices) {
                val p = pixels[i]
                val r = Color.red(p)
                val g = Color.green(p)
                val b = Color.blue(p)
                val lum = (r * 299 + g * 587 + b * 114) / 1000
                val chroma = max(r, max(g, b)) - min(r, min(g, b))
                isDark[i] = lum <= 45 && chroma <= 28
            }

            val visited = BooleanArray(gridW * gridH)
            val queue = IntArray(gridW * gridH)
            val boxes = mutableListOf<Rect>()
            val scaleX = bitmap.width.toFloat() / gridW.toFloat()
            val scaleY = bitmap.height.toFloat() / gridH.toFloat()

            for (startIdx in pixels.indices) {
                if (!isDark[startIdx] || visited[startIdx]) continue
                var head = 0
                var tail = 0
                queue[tail++] = startIdx
                visited[startIdx] = true

                var minX = gridW
                var maxX = 0
                var minY = gridH
                var maxY = 0
                var count = 0

                while (head < tail) {
                    val idx = queue[head++]
                    val x = idx % gridW
                    val y = idx / gridW
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                    count++

                    val neighbors = intArrayOf(
                        if (x > 0) idx - 1 else -1,
                        if (x + 1 < gridW) idx + 1 else -1,
                        if (y > 0) idx - gridW else -1,
                        if (y + 1 < gridH) idx + gridW else -1
                    )
                    for (n in neighbors) {
                        if (n >= 0 && isDark[n] && !visited[n]) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                }

                val bw = maxX - minX + 1
                val bh = maxY - minY + 1
                val area = bw * bh
                if (bw in (gridW * 0.14f).toInt()..(gridW * 0.88f).toInt() &&
                    bh in 6..(gridH * 0.30f).toInt() &&
                    area > 0 && count.toFloat() / area.toFloat() in 0.48f..0.95f
                ) {
                    // Check for bright text pixels inside the dark bounding box
                    var brightInside = 0
                    for (yy in minY..maxY) {
                        for (xx in minX..maxX) {
                            if (pixelLuminance(pixels[yy * gridW + xx]) >= 165) {
                                brightInside++
                            }
                        }
                    }
                    val brightRatio = brightInside.toFloat() / area.toFloat()
                    if (brightRatio in 0.03f..0.48f) {
                        val leftFrac = minX.toFloat() / gridW
                        val topFrac = minY.toFloat() / gridH
                        val rightFrac = (maxX + 1).toFloat() / gridW
                        val bottomFrac = (maxY + 1).toFloat() / gridH
                        if (!NexusOcrNarrator.isBoxOverlappingAnyExclusion(leftFrac, topFrac, rightFrac, bottomFrac, exclusionRects) &&
                            (imageBounds.isEmpty() || NexusOcrNarrator.isBoxInsideOrNearAnyImage(leftFrac, topFrac, rightFrac, bottomFrac, imageBounds))
                        ) {
                            boxes.add(
                                Rect(
                                    (minX * scaleX).toInt(),
                                    (minY * scaleY).toInt(),
                                    ((maxX + 1) * scaleX).toInt().coerceAtMost(bitmap.width),
                                    ((maxY + 1) * scaleY).toInt().coerceAtMost(bitmap.height)
                                )
                            )
                        }
                    }
                }
            }
            boxes
        } finally {
            if (thumb !== bitmap && !thumb.isRecycled) {
                thumb.recycle()
            }
        }
    }

    private fun mergeNearbyCandidates(
        candidates: List<BubbleCandidate>,
        bmpW: Int,
        bmpH: Int
    ): List<BubbleCandidate> {
        if (candidates.size <= 1) return candidates
        val ordered = candidates.sortedWith(compareBy({ it.rect.top }, { it.rect.left }))
        val merged = mutableListOf<BubbleCandidate>()
        val maxGapY = (bmpH * 0.030f).toInt().coerceAtLeast(18)
        val maxOverlapSlackX = (bmpW * 0.025f).toInt().coerceAtLeast(12)
        val maxCenterDiffX = (bmpW * 0.11f).toInt().coerceAtLeast(36)
        val maxCombinedWidth = (bmpW * 0.68f).toInt()

        for (cand in ordered) {
            val matchIdx = merged.indexOfLast { prev ->
                val vGap = cand.rect.top - prev.rect.bottom
                val hOverlap = min(prev.rect.right, cand.rect.right) - max(prev.rect.left, cand.rect.left)
                val prevCenterX = (prev.rect.left + prev.rect.right) / 2
                val candCenterX = (cand.rect.left + cand.rect.right) / 2
                val combinedW = max(prev.rect.right, cand.rect.right) - min(prev.rect.left, cand.rect.left)
                vGap in (-maxGapY / 2)..maxGapY &&
                    (hOverlap > -maxOverlapSlackX || abs(prevCenterX - candCenterX) <= maxCenterDiffX) &&
                    combinedW <= maxCombinedWidth
            }
            if (matchIdx >= 0) {
                val prev = merged[matchIdx]
                merged[matchIdx] = BubbleCandidate(
                    rect = Rect(
                        min(prev.rect.left, cand.rect.left),
                        min(prev.rect.top, cand.rect.top),
                        max(prev.rect.right, cand.rect.right),
                        max(prev.rect.bottom, cand.rect.bottom)
                    ),
                    stage1Text = NexusOcrNarrator.cleanOcrText("${prev.stage1Text} ${cand.stage1Text}"),
                    preferInvert = prev.preferInvert || cand.preferInvert
                )
            } else {
                merged.add(cand)
            }
        }
        return merged
    }

    fun pickBetterOcrText(stage1: String, stage2: String): String {
        val c1 = NexusOcrNarrator.cleanOcrText(stage1)
        val c2 = NexusOcrNarrator.cleanOcrText(stage2)
        if (c2.isBlank()) return c1
        if (c1.isBlank()) return c2
        // Prefer Stage-2 cropped+upscaled result unless it collapsed into tiny garbage
        val l1 = c1.count { it.isLetter() }
        val l2 = c2.count { it.isLetter() }
        return if (l2 >= max(2, (l1 * 0.65f).toInt())) c2 else c1
    }

    /**
     * Cleans comic-font OCR glitches (like '|' borders, 'l' instead of 'I', '0' inside words)
     * and converts ALL-CAPS comic lettering into natural Portuguese sentence case so TTS
     * reads fluently instead of spelling words letter-by-letter.
     */
    fun normalizeComicSpeechText(raw: String): String {
        var text = NexusOcrNarrator.cleanOcrText(raw)
        if (text.isBlank()) return ""

        // Strip stray vertical frame border characters at token boundaries
        text = text.replace(Regex("""(^|\s)[|¦\[\]_]+|([|¦\[\]_]+)(\s|$)"""), " ")

        // Fix common ALL-CAPS comic-font OCR confusions inside mostly-uppercase words
        text = text.split(Regex("\\s+")).joinToString(" ") { token ->
            fixUppercaseComicToken(token)
        }

        text = text.replace(Regex("""\s+([,.!?;:])"""), "$1")
            .replace(Regex("""\.{4,}"""), "...")
            .replace(Regex("""([!?])\1{2,}"""), "$1$1")
            .replace(Regex("""\s+"""), " ")
            .trim()

        // Convert ALL-CAPS comic dialogue to natural sentence case for smooth TTS
        val letters = text.filter { it.isLetter() }
        val upperCount = letters.count { it.isUpperCase() }
        if (letters.length >= 4 && upperCount.toFloat() / letters.length.toFloat() >= 0.72f) {
            text = toPortugueseSentenceCase(text)
        }
        return text
    }

    private fun fixUppercaseComicToken(token: String): String {
        if (token.isBlank()) return token
        val letters = token.filter { it.isLetter() }
        if (letters.isEmpty()) return token
        val upperRatio = letters.count { it.isUpperCase() }.toFloat() / letters.length.toFloat()
        if (upperRatio < 0.5f && !(token.length >= 3 && token.any { it.isUpperCase() })) {
            return token
        }
        // Replace 'l' -> 'I', '0' -> 'O', '1' -> 'I', '|' -> 'I' inside uppercase words
        val sb = StringBuilder(token.length)
        for (i in token.indices) {
            val ch = token[i]
            val prevIsLetter = i > 0 && token[i - 1].isLetter()
            val nextIsLetter = i + 1 < token.length && token[i + 1].isLetter()
            val prevIsUpper = i > 0 && token[i - 1].isUpperCase()
            val nextIsUpper = i + 1 < token.length && token[i + 1].isUpperCase()
            val replaced = when {
                ch == 'l' && (prevIsUpper || nextIsUpper) -> 'I'
                ch == '|' && (prevIsLetter || nextIsLetter) -> 'I'
                ch == '0' && (prevIsLetter || nextIsLetter) -> 'O'
                ch == '1' && (prevIsUpper || nextIsUpper) -> 'I'
                else -> ch
            }
            sb.append(replaced)
        }
        return sb.toString()
    }

    private fun toPortugueseSentenceCase(input: String): String {
        val lower = input.lowercase(Locale.forLanguageTag("pt-BR"))
        val sb = StringBuilder(lower.length)
        var capitalizeNext = true
        for (ch in lower) {
            if (capitalizeNext && ch.isLetter()) {
                sb.append(ch.titlecaseChar())
                capitalizeNext = false
            } else {
                sb.append(ch)
                if (ch == '.' || ch == '!' || ch == '?') {
                    capitalizeNext = true
                }
            }
        }
        return sb.toString()
    }

    fun sortReadingOrder(
        segments: List<OcrTextSegment>,
        mangaRtlOrder: Boolean
    ): List<OcrTextSegment> {
        return segments.sortedWith(
            compareBy<OcrTextSegment>(
                { (it.topFraction / 0.06f).toInt() },
                { if (mangaRtlOrder) -it.rightFraction else it.leftFraction }
            )
        )
    }

    private fun padRect(rect: Rect, maxW: Int, maxH: Int, padPxX: Int, padPxY: Int): Rect {
        return Rect(
            (rect.left - padPxX).coerceIn(0, maxW - 1),
            (rect.top - padPxY).coerceIn(0, maxH - 1),
            (rect.right + padPxX).coerceIn(1, maxW),
            (rect.bottom + padPxY).coerceIn(1, maxH)
        )
    }

    private fun rectOverlapRatio(a: Rect, b: Rect): Float {
        val interL = max(a.left, b.left)
        val interT = max(a.top, b.top)
        val interR = min(a.right, b.right)
        val interB = min(a.bottom, b.bottom)
        if (interR <= interL || interB <= interT) return 0f
        val interArea = (interR - interL).toFloat() * (interB - interT).toFloat()
        val minArea = min(a.width() * a.height(), b.width() * b.height()).coerceAtLeast(1).toFloat()
        return interArea / minArea
    }

    private fun pixelLuminance(pixel: Int): Int {
        return (Color.red(pixel) * 299 + Color.green(pixel) * 587 + Color.blue(pixel) * 114) / 1000
    }
}
