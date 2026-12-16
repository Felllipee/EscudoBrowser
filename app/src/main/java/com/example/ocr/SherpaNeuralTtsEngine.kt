package com.example.ocr

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.k2fsa.sherpa.onnx.GeneratedAudio
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream
import kotlin.math.roundToInt

/**
 * Offline neural voice TTS engine powered by sherpa-onnx + Piper pt_BR (vits-piper-pt_BR-dii-high-int8).
 * Extracts bundled voice assets once to internal storage and plays PCM audio via AudioTrack
 * with lookahead pre-synthesis for zero-lag bubble-to-bubble narration.
 */
class SherpaNeuralTtsEngine(
    context: Context,
    private val scope: CoroutineScope
) {
    private val appContext = context.applicationContext
    private val initMutex = Mutex()
    private val synthMutex = Mutex()

    @Volatile
    private var offlineTts: OfflineTts? = null

    @Volatile
    private var initializationFailed = false

    @Volatile
    private var activeTrack: AudioTrack? = null

    private var playbackJob: Job? = null
    private val prefetchCache = ConcurrentHashMap<String, GeneratedAudio>()

    val isReady: Boolean
        get() = offlineTts != null && !initializationFailed

    suspend fun warmUp(): Boolean = ensureInitialized() != null

    private suspend fun ensureInitialized(): OfflineTts? {
        offlineTts?.let { return it }
        if (initializationFailed) return null
        return initMutex.withLock {
            offlineTts?.let { return@withLock it }
            if (initializationFailed) return@withLock null
            withContext(Dispatchers.IO) {
                try {
                    val baseDir = File(appContext.filesDir, "piper_pt_br")
                    val readyMarker = File(baseDir, ".ready_v1")
                    val modelFile = File(baseDir, "pt_BR-dii-high.onnx")
                    val tokensFile = File(baseDir, "tokens.txt")
                    val espeakDir = File(baseDir, "espeak-ng-data")

                    if (!readyMarker.exists() || !modelFile.exists() || !tokensFile.exists() || !espeakDir.exists()) {
                        if (!baseDir.exists()) baseDir.mkdirs()
                        copyAssetFile("piper_pt_br/pt_BR-dii-high.onnx", modelFile)
                        copyAssetFile("piper_pt_br/tokens.txt", tokensFile)
                        unzipEspeakData("piper_pt_br/espeak-ng-data.zip", baseDir)
                        readyMarker.writeText("ok")
                    }

                    val vitsConfig = OfflineTtsVitsModelConfig(
                        model = modelFile.absolutePath,
                        lexicon = "",
                        tokens = tokensFile.absolutePath,
                        dataDir = espeakDir.absolutePath,
                        noiseScale = 0.667f,
                        noiseScaleW = 0.8f,
                        lengthScale = 1.0f
                    )
                    val modelConfig = OfflineTtsModelConfig(
                        vits = vitsConfig,
                        numThreads = 2,
                        debug = false,
                        provider = "cpu"
                    )
                    val config = OfflineTtsConfig(
                        model = modelConfig
                    )
                    val created = OfflineTts(assetManager = null, config = config)
                    offlineTts = created
                    Log.i(TAG, "Sherpa Piper pt-BR neural TTS ready (sampleRate=${created.sampleRate()})")
                    created
                } catch (t: Throwable) {
                    initializationFailed = true
                    Log.w(TAG, "Sherpa Piper neural TTS unavailable: ${t.message}")
                    null
                }
            }
        }
    }

    fun prefetch(text: String, speechRate: Float) {
        val clean = text.trim()
        if (clean.isBlank() || !isReady) return
        val cacheKey = cacheKey(clean, speechRate)
        if (prefetchCache.containsKey(cacheKey)) return
        scope.launch(Dispatchers.Default) {
            try {
                val engine = ensureInitialized() ?: return@launch
                if (prefetchCache.size > 3) prefetchCache.clear()
                val audio = synthMutex.withLock {
                    engine.generate(text = clean, sid = 0, speed = speechRate.coerceIn(0.6f, 2.0f))
                }
                if (audio.samples.isNotEmpty()) {
                    prefetchCache[cacheKey] = audio
                }
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Synthesizes and plays [text] on AudioTrack. Invokes [onFinished] on completion (unless stopped).
     * Returns true if playback started via Sherpa, false if caller should fall back to Android TTS.
     */
    fun speak(
        text: String,
        speechRate: Float,
        onFinished: () -> Unit
    ): Boolean {
        val engine = offlineTts ?: return false
        val clean = text.trim()
        if (clean.isBlank()) return false

        stopPlaybackOnly()
        playbackJob = scope.launch(Dispatchers.Default) {
            try {
                val speed = speechRate.coerceIn(0.6f, 2.0f)
                val key = cacheKey(clean, speed)
                val audio = prefetchCache.remove(key) ?: synthMutex.withLock {
                    engine.generate(text = clean, sid = 0, speed = speed)
                }
                ensureActive()

                val samples = audio.samples
                val sampleRate = audio.sampleRate.coerceAtLeast(16000)
                if (samples.isEmpty()) {
                    withContext(Dispatchers.Main) { onFinished() }
                    return@launch
                }

                playPcmSamples(samples, sampleRate)
                ensureActive()
                withContext(Dispatchers.Main) {
                    onFinished()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Sherpa audio playback error: ${t.message}")
                withContext(Dispatchers.Main) {
                    onFinished()
                }
            }
        }
        return true
    }

    private suspend fun playPcmSamples(samples: FloatArray, sampleRate: Int) =
        withContext(Dispatchers.IO) {
            val pcm16 = ShortArray(samples.size) { i ->
                val clamped = samples[i].coerceIn(-1.0f, 1.0f)
                (clamped * 32767.0f).roundToInt().toShort()
            }

            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            activeTrack = track
            try {
                track.play()
                val chunkSize = 2048
                var offset = 0
                while (offset < pcm16.size) {
                    coroutineContext.ensureActive()
                    val count = minOf(chunkSize, pcm16.size - offset)
                    val written = track.write(pcm16, offset, count)
                    if (written < 0) break
                    offset += written
                }
                // Wait for AudioTrack ring buffer drain so the last syllable is never clipped
                coroutineContext.ensureActive()
                val tailMs = ((minBuf.toLong() * 1000L) / sampleRate.coerceAtLeast(16000)).coerceIn(150L, 420L)
                kotlinx.coroutines.delay(tailMs)
            } finally {
                if (activeTrack === track) {
                    activeTrack = null
                }
                try {
                    track.pause()
                    track.flush()
                    track.release()
                } catch (_: Exception) {
                }
            }
        }

    fun stop() {
        stopPlaybackOnly()
        prefetchCache.clear()
    }

    private fun stopPlaybackOnly() {
        playbackJob?.cancel()
        playbackJob = null
        activeTrack?.let { track ->
            activeTrack = null
            try {
                track.pause()
                track.flush()
                track.release()
            } catch (_: Exception) {
            }
        }
    }

    fun release() {
        stop()
        try {
            offlineTts?.release()
        } catch (_: Exception) {
        }
        offlineTts = null
    }

    private fun copyAssetFile(assetPath: String, destFile: File) {
        appContext.assets.open(assetPath).use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
    }

    private fun unzipEspeakData(assetZipPath: String, targetParentDir: File) {
        val parentCanonical = targetParentDir.canonicalPath
        appContext.assets.open(assetZipPath).use { raw ->
            ZipInputStream(raw.buffered()).use { zis ->
                var entry = zis.nextEntry
                val buffer = ByteArray(8192)
                while (entry != null) {
                    val outFile = File(targetParentDir, entry.name)
                    if (!outFile.canonicalPath.startsWith(parentCanonical)) {
                        throw SecurityException("Invalid zip entry: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        outFile.outputStream().use { fos ->
                            var len = zis.read(buffer)
                            while (len > 0) {
                                fos.write(buffer, 0, len)
                                len = zis.read(buffer)
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
    }

    private fun cacheKey(text: String, speed: Float): String {
        return "${(speed * 100).roundToInt()}|$text"
    }

    companion object {
        private const val TAG = "SherpaNeuralTts"
    }
}
