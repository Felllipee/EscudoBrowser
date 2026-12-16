package com.example.ocr

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale

class GeminiComicVisionTranslator {

    private val comicSegmentSchema = Schema.obj(
        properties = mapOf(
            "originalText" to Schema.string(
                description = "Texto exato reconhecido na imagem (mesmo em escrita manuscrita, cursiva, artistica, estilizada, vertical ou SFX)."
            ),
            "translatedPt" to Schema.string(
                description = "Traducao natural e fiel para portugues do Brasil (pt-BR). Se ja estiver em portugues, retorne o texto corrigido sem quebras artificiais."
            ),
            "sourceLanguage" to Schema.enumeration(
                values = listOf("pt", "en", "ja", "ko", "zh", "other"),
                description = "Idioma original predominante: pt (portugues), en (ingles), ja (japones), ko (coreano), zh (mandarim/chines) ou other."
            ),
            "writingStyle" to Schema.enumeration(
                values = listOf("dialogue", "narration", "handwritten", "artistic_sfx", "sign"),
                description = "Estilo tipografico detectado na imagem."
            ),
            "left" to Schema.integer(description = "Coordenada X esquerda normalizada de 0 a 1000."),
            "top" to Schema.integer(description = "Coordenada Y superior normalizada de 0 a 1000."),
            "right" to Schema.integer(description = "Coordenada X direita normalizada de 0 a 1000."),
            "bottom" to Schema.integer(description = "Coordenada Y inferior normalizada de 0 a 1000.")
        )
    )

    private val comicPageSchema = Schema.obj(
        properties = mapOf(
            "segments" to Schema.array(
                items = comicSegmentSchema,
                description = "Lista de falas, caixas de narracao e textos visiveis dentro das imagens da pagina na ordem natural de leitura."
            )
        )
    )

    private val sharedSystemInstruction = content {
        text(
            """
            Você é um sistema especializado em OCR visual multimodal e tradução em tempo real para leitura de quadrinhos, mangás, manhwas, manhuas e imagens da web.
            Regras obrigatórias:
            1. Leia TODOS os textos visíveis dentro dos painéis e imagens da tela nos idiomas: Inglês (en), Japonês (ja, incluindo escrita vertical da direita para a esquerda), Coreano/Hangul (ko), Mandarim/Chinês simplificado ou tradicional (zh) e Português (pt).
            2. Reconheça diferentes estilos de escrita: balões digitais padrão, escrita manuscrita/cursiva, tipografia artística/pincel/estilizada, caixas de narração, placas e onomatopeias/SFX expressivas.
            3. Traduza de forma natural, fluida e precisa qualquer texto que NÃO esteja em português para Português do Brasil (pt-BR), pronto para narração em voz alta. Para onomatopeias estrangeiras, forneça uma adaptação clara entre parênteses ou equivalente sonoro em português.
            4. Se o texto já estiver em português, mantenha em pt-BR natural corrigindo apenas hifenizações de quebra de linha.
            5. IGNORE completamente botões/menus/barras de legenda do navegador, URLs, números isolados de página e marcas d'água/créditos de scan como "crytal", "crystal", "rystalcomics.com", "crystalcomics.com", "guerra contra todos os buxas", "todos os buxas" ou qualquer variação parcial/traduzida.
            6. Ordene os segmentos na ordem correta de leitura do painel (cima para baixo; em páginas japonesas verticais, respeite direita-para-esquerda dentro da mesma faixa vertical).
            7. Forneça as caixas delimitadoras normalizadas na escala 0..1000 relativas à imagem enviada. Se não houver texto legível nas imagens, retorne uma lista vazia.
            """.trimIndent()
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = comicPageSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = sharedSystemInstruction
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = sharedSystemInstruction
        )
    }

    suspend fun recognizeAndTranslate(
        viewportBitmap: Bitmap,
        imageBounds: List<ImageRectFraction>,
        exclusionRects: List<ImageRectFraction> = emptyList()
    ): List<OcrTextSegment> {
        val bitmapForAi = prepareBitmapForAi(viewportBitmap)
        val shouldRecycleCopy = bitmapForAi !== viewportBitmap
        try {
            val boundsHint = if (imageBounds.isNotEmpty()) {
                val regions = imageBounds.take(8).joinToString("; ") { rect ->
                    "[${(rect.left * 1000).toInt()},${(rect.top * 1000).toInt()},${(rect.right * 1000).toInt()},${(rect.bottom * 1000).toInt()}]"
                }
                "Foque prioritariamente nas regiões de imagem de quadrinho (escala 0..1000): $regions. "
            } else {
                ""
            }

            val prompt = content {
                image(bitmapForAi)
                text(
                    "${boundsHint}Extraia os balões, narrações e textos estilizados visíveis nas imagens, identifique idioma e estilo de escrita, e traduza tudo para português do Brasil no JSON."
                )
            }

            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                throw IllegalStateException("O modelo de IA retornou resposta vazia.")
            }

            return parseStructuredSegmentsJson(jsonString, imageBounds, exclusionRects)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini Vision OCR timed out after fallback attempt", e)
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini Vision OCR failed", e)
            throw e
        } finally {
            if (shouldRecycleCopy && !bitmapForAi.isRecycled) {
                bitmapForAi.recycle()
            }
        }
    }

    private fun prepareBitmapForAi(source: Bitmap): Bitmap {
        val maxWidth = 1280
        val maxHeight = 2200
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val scale = minOf(
            maxWidth.toFloat() / w.toFloat(),
            maxHeight.toFloat() / h.toFloat(),
            1.0f
        )
        return if (scale < 0.99f) {
            val targetW = (w * scale).toInt().coerceAtLeast(1)
            val targetH = (h * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(source, targetW, targetH, true)
        } else {
            source
        }
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.ROOT)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    companion object {
        private const val TAG = "GeminiComicTranslator"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )

        fun parseStructuredSegmentsJson(
            jsonString: String,
            imageBounds: List<ImageRectFraction>,
            exclusionRects: List<ImageRectFraction> = emptyList()
        ): List<OcrTextSegment> {
            val root = JSONObject(jsonString)
            val segmentsArray = root.optJSONArray("segments") ?: return emptyList()
            val results = mutableListOf<OcrTextSegment>()

            for (i in 0 until segmentsArray.length()) {
                val item = segmentsArray.optJSONObject(i) ?: continue
                val rawOriginal = item.optString("originalText", "")
                val rawTranslated = item.optString("translatedPt", "")
                val sourceLanguage = item.optString("sourceLanguage", "other")
                    .lowercase(Locale.ROOT)
                    .ifBlank { "other" }
                val writingStyle = item.optString("writingStyle", "dialogue")
                    .lowercase(Locale.ROOT)
                    .ifBlank { "dialogue" }

                val originalClean = NexusOcrNarrator.cleanOcrText(
                    NexusOcrNarrator.stripIgnoredWatermarks(rawOriginal.split("\n"))
                )
                val translatedClean = NexusOcrNarrator.cleanOcrText(
                    NexusOcrNarrator.stripIgnoredWatermarks(rawTranslated.split("\n"))
                )

                val effectiveSpoken = translatedClean.ifBlank { originalClean }
                if (effectiveSpoken.isBlank() ||
                    !NexusOcrNarrator.isReadableDialogue(effectiveSpoken) ||
                    NexusOcrNarrator.shouldIgnoreWatermarkOrCredit(effectiveSpoken) ||
                    NexusOcrNarrator.shouldIgnoreWatermarkOrCredit(originalClean) ||
                    NexusOcrNarrator.isAppUiChromeText(effectiveSpoken) ||
                    NexusOcrNarrator.isAppUiChromeText(originalClean)
                ) {
                    continue
                }

                val leftFrac = (item.optInt("left", 0) / 1000f).coerceIn(0f, 1f)
                val topFrac = (item.optInt("top", 0) / 1000f).coerceIn(0f, 1f)
                val rightFrac = (item.optInt("right", 1000) / 1000f)
                    .coerceIn((leftFrac + 0.01f).coerceAtMost(1f), 1f)
                val bottomFrac = (item.optInt("bottom", 1000) / 1000f)
                    .coerceIn((topFrac + 0.01f).coerceAtMost(1f), 1f)

                if (NexusOcrNarrator.isBoxOverlappingAnyExclusion(leftFrac, topFrac, rightFrac, bottomFrac, exclusionRects)) {
                    continue
                }

                val centerX = (leftFrac + rightFrac) * 0.5f
                val centerY = (topFrac + bottomFrac) * 0.5f

                // Ignore our own tight floating corner icons
                if ((centerY < 0.12f && centerX > 0.84f) || (centerY > 0.89f && centerX > 0.82f)) {
                    continue
                }

                // Restrict to comic/web image bounds when web page bounds are known
                if (imageBounds.isNotEmpty() &&
                    !NexusOcrNarrator.isBoxInsideOrNearAnyImage(leftFrac, topFrac, rightFrac, bottomFrac, imageBounds)
                ) {
                    continue
                }

                val key = NexusOcrNarrator.normalizeDedupeKey(
                    originalClean.ifBlank { effectiveSpoken }
                )
                if (key == "ocractivo" || key == "narrar" || key == "pausar" || key.startsWith("narrando")) {
                    continue
                }

                results.add(
                    OcrTextSegment(
                        text = effectiveSpoken,
                        originalText = originalClean.ifBlank { effectiveSpoken },
                        sourceLanguage = sourceLanguage,
                        writingStyle = writingStyle,
                        normalizedKey = key,
                        leftFraction = leftFrac,
                        topFraction = topFrac,
                        rightFraction = rightFrac,
                        bottomFraction = bottomFrac
                    )
                )
            }

            return results
        }

        fun formatLanguageBadge(sourceLanguage: String): String {
            return when (sourceLanguage.lowercase(Locale.ROOT)) {
                "en" -> "EN → PT"
                "ja" -> "JA → PT"
                "ko" -> "KO → PT"
                "zh" -> "ZH → PT"
                "pt" -> "PT"
                else -> "IA → PT"
            }
        }

        fun formatStyleLabel(writingStyle: String): String {
            return when (writingStyle.lowercase(Locale.ROOT)) {
                "handwritten" -> "Manuscrito"
                "artistic_sfx" -> "Estilizado / SFX"
                "narration" -> "Narração"
                "sign" -> "Placa"
                else -> "Balão"
            }
        }
    }
}
