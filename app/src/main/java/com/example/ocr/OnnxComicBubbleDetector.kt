package com.example.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.max
import kotlin.math.min

data class DetectedBubbleBox(
    val rect: Rect,
    val labelId: Int,
    val confidence: Float
) {
    val isBubbleContainer: Boolean get() = labelId == LABEL_BUBBLE
    val isBubbleText: Boolean get() = labelId == LABEL_TEXT_BUBBLE
    val isFreeText: Boolean get() = labelId == LABEL_TEXT_FREE

    companion object {
        const val LABEL_BUBBLE = 0
        const val LABEL_TEXT_BUBBLE = 1
        const val LABEL_TEXT_FREE = 2
    }
}

/**
 * On-device RT-DETR-v2 ONNX comic speech bubble & text detector.
 * Bundled model: assets/models/comic_detector.onnx (640x640 RGB, classes: bubble, text_bubble, text_free).
 */
class OnnxComicBubbleDetector(context: Context) {

    private val appContext = context.applicationContext
    private val initMutex = Mutex()
    private val inferMutex = Mutex()

    @Volatile
    private var env: OrtEnvironment? = null

    @Volatile
    private var session: OrtSession? = null

    @Volatile
    private var initializationFailed = false

    val isReady: Boolean
        get() = session != null && !initializationFailed

    suspend fun warmUp(): Boolean = ensureSession() != null

    private suspend fun ensureSession(): OrtSession? {
        session?.let { return it }
        if (initializationFailed) return null
        return initMutex.withLock {
            session?.let { return@withLock it }
            if (initializationFailed) return@withLock null
            withContext(Dispatchers.IO) {
                try {
                    val modelDir = File(appContext.filesDir, "models")
                    if (!modelDir.exists()) modelDir.mkdirs()
                    val modelFile = File(modelDir, MODEL_FILE_NAME)
                    if (!modelFile.exists() || modelFile.length() < 1_000_000L) {
                        appContext.assets.open(MODEL_ASSET_PATH).use { input ->
                            modelFile.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        }
                    }
                    val ortEnv = OrtEnvironment.getEnvironment()
                    val opts = OrtSession.SessionOptions().apply {
                        setIntraOpNumThreads(2)
                        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                    }
                    val created = ortEnv.createSession(modelFile.absolutePath, opts)
                    env = ortEnv
                    session = created
                    Log.i(TAG, "ONNX comic bubble detector ready (${modelFile.length()} bytes)")
                    created
                } catch (t: Throwable) {
                    initializationFailed = true
                    Log.w(TAG, "ONNX comic detector unavailable in current environment: ${t.message}")
                    null
                }
            }
        }
    }

    suspend fun detectBubbles(
        bitmap: Bitmap,
        imageBounds: List<ImageRectFraction>,
        exclusionRects: List<ImageRectFraction>
    ): List<DetectedBubbleBox> {
        val activeSession = ensureSession() ?: return emptyList()
        val activeEnv = env ?: return emptyList()

        return withContext(Dispatchers.Default) {
            inferMutex.withLock {
                val origW = bitmap.width.coerceAtLeast(1)
                val origH = bitmap.height.coerceAtLeast(1)
                val scaled = if (origW != INPUT_SIZE || origH != INPUT_SIZE) {
                    Bitmap.createScaledBitmap(bitmap, INPUT_SIZE, INPUT_SIZE, true)
                } else {
                    bitmap
                }

                try {
                    val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
                    scaled.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

                    val planeSize = INPUT_SIZE * INPUT_SIZE
                    val floatArray = FloatArray(3 * planeSize)
                    val inv255 = 1.0f / 255.0f
                    for (i in 0 until planeSize) {
                        val p = pixels[i]
                        floatArray[i] = Color.red(p) * inv255
                        floatArray[planeSize + i] = Color.green(p) * inv255
                        floatArray[planeSize * 2 + i] = Color.blue(p) * inv255
                    }

                    val imageTensor = OnnxTensor.createTensor(
                        activeEnv,
                        FloatBuffer.wrap(floatArray),
                        longArrayOf(1L, 3L, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
                    )
                    val sizeTensor = OnnxTensor.createTensor(
                        activeEnv,
                        LongBuffer.wrap(longArrayOf(origH.toLong(), origW.toLong())),
                        longArrayOf(1L, 2L)
                    )

                    val inputs = mapOf(
                        "images" to imageTensor,
                        "orig_target_sizes" to sizeTensor
                    )

                    try {
                        activeSession.run(inputs).use { result ->
                            val rawLabels = (result.get("labels").get().value as? Array<*>)
                                ?.firstOrNull() as? LongArray ?: return@withLock emptyList()
                            val rawBoxes = (result.get("boxes").get().value as? Array<*>)
                                ?.firstOrNull() as? Array<*> ?: return@withLock emptyList()
                            val rawScores = (result.get("scores").get().value as? Array<*>)
                                ?.firstOrNull() as? FloatArray ?: return@withLock emptyList()

                            val parsed = mutableListOf<DetectedBubbleBox>()
                            val count = min(rawLabels.size, min(rawBoxes.size, rawScores.size))
                            for (i in 0 until count) {
                                val score = rawScores[i]
                                if (score < SCORE_THRESHOLD) continue
                                val labelId = rawLabels[i].toInt()
                                val boxFloats = rawBoxes[i] as? FloatArray ?: continue
                                if (boxFloats.size < 4) continue

                                val left = boxFloats[0].toInt().coerceIn(0, origW - 1)
                                val top = boxFloats[1].toInt().coerceIn(0, origH - 1)
                                val right = boxFloats[2].toInt().coerceIn(left + 1, origW)
                                val bottom = boxFloats[3].toInt().coerceIn(top + 1, origH)
                                if ((right - left) < 18 || (bottom - top) < 14) continue

                                val leftFrac = left.toFloat() / origW.toFloat()
                                val topFrac = top.toFloat() / origH.toFloat()
                                val rightFrac = right.toFloat() / origW.toFloat()
                                val bottomFrac = bottom.toFloat() / origH.toFloat()

                                if (NexusOcrNarrator.isBoxOverlappingAnyExclusion(
                                        leftFrac, topFrac, rightFrac, bottomFrac, exclusionRects
                                    )
                                ) {
                                    continue
                                }
                                if (imageBounds.isNotEmpty() && !NexusOcrNarrator.isBoxInsideOrNearAnyImage(
                                        leftFrac, topFrac, rightFrac, bottomFrac, imageBounds
                                    )
                                ) {
                                    continue
                                }

                                parsed.add(
                                    DetectedBubbleBox(
                                        rect = Rect(left, top, right, bottom),
                                        labelId = labelId,
                                        confidence = score
                                    )
                                )
                            }

                            filterAndDeduplicateDetections(parsed)
                        }
                    } finally {
                        imageTensor.close()
                        sizeTensor.close()
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "ONNX bubble detection failed for frame: ${t.message}")
                    emptyList()
                } finally {
                    if (scaled !== bitmap && !scaled.isRecycled) {
                        scaled.recycle()
                    }
                }
            }
        }
    }

    fun close() {
        try {
            session?.close()
        } catch (_: Exception) {
        }
        session = null
        try {
            env?.close()
        } catch (_: Exception) {
        }
        env = null
    }

    companion object {
        private const val TAG = "OnnxBubbleDetector"
        private const val MODEL_ASSET_PATH = "models/comic_detector.onnx"
        private const val MODEL_FILE_NAME = "comic_detector.onnx"
        private const val INPUT_SIZE = 640
        private const val SCORE_THRESHOLD = 0.42f

        /**
         * Deduplicates overlapping RT-DETR detections:
         * - Drops outer `bubble` boxes when a tighter `text_bubble` box already sits inside it
         *   so the same dialogue isn't cropped and narrated twice.
         * - Applies IoU Non-Maximum Suppression across remaining boxes.
         */
        fun filterAndDeduplicateDetections(raw: List<DetectedBubbleBox>): List<DetectedBubbleBox> {
            if (raw.isEmpty()) return emptyList()

            val textBubbles = raw.filter { it.isBubbleText }
            val filtered = raw.filter { candidate ->
                if (!candidate.isBubbleContainer) {
                    true
                } else {
                    // Keep `bubble` only if no `text_bubble` is already nested inside it
                    val hasNestedTextBubble = textBubbles.any { tb ->
                        containmentRatio(inner = tb.rect, outer = candidate.rect) >= 0.55f
                    }
                    !hasNestedTextBubble
                }
            }

            // NMS prioritizing text_bubble & text_free over generic bubble, then confidence
            val sorted = filtered.sortedWith(
                compareByDescending<DetectedBubbleBox> {
                    if (it.isBubbleText) 2 else if (it.isFreeText) 1 else 0
                }.thenByDescending { it.confidence }
            )

            val kept = mutableListOf<DetectedBubbleBox>()
            for (cand in sorted) {
                val overlapsExisting = kept.any { existing ->
                    iou(existing.rect, cand.rect) >= 0.45f ||
                        containmentRatio(cand.rect, existing.rect) >= 0.78f ||
                        containmentRatio(existing.rect, cand.rect) >= 0.78f
                }
                if (!overlapsExisting) {
                    kept.add(cand)
                }
            }
            return kept
        }

        private fun containmentRatio(inner: Rect, outer: Rect): Float {
            val interL = max(inner.left, outer.left)
            val interT = max(inner.top, outer.top)
            val interR = min(inner.right, outer.right)
            val interB = min(inner.bottom, outer.bottom)
            if (interR <= interL || interB <= interT) return 0f
            val interArea = (interR - interL).toFloat() * (interB - interT).toFloat()
            val innerArea = (inner.width() * inner.height()).coerceAtLeast(1).toFloat()
            return interArea / innerArea
        }

        private fun iou(a: Rect, b: Rect): Float {
            val interL = max(a.left, b.left)
            val interT = max(a.top, b.top)
            val interR = min(a.right, b.right)
            val interB = min(a.bottom, b.bottom)
            if (interR <= interL || interB <= interT) return 0f
            val interArea = (interR - interL).toFloat() * (interB - interT).toFloat()
            val areaA = (a.width() * a.height()).coerceAtLeast(1).toFloat()
            val areaB = (b.width() * b.height()).coerceAtLeast(1).toFloat()
            return interArea / (areaA + areaB - interArea).coerceAtLeast(1f)
        }
    }
}
