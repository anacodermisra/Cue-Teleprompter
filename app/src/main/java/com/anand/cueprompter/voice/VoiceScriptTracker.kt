package com.anand.cueprompter.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.anand.cueprompter.media.SharedMicRecorder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min

class ScriptWordAligner(scriptText: String) {
    data class WordToken(val display: String, val normalized: String)

    val tokens: List<WordToken> = scriptText
        .trim()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .map { WordToken(display = it, normalized = normalize(it)) }

    @Volatile
    var currentIndex: Int = 0
        private set

    fun reset() {
        currentIndex = 0
    }

    fun jumpTo(index: Int) {
        currentIndex = index.coerceIn(0, (tokens.size - 1).coerceAtLeast(0))
    }

    fun onSpokenText(spoken: String): Int {
        if (tokens.isEmpty()) return 0
        val spokenWords = spoken
            .split(Regex("\\s+"))
            .map { normalize(it) }
            .filter { it.isNotEmpty() }
        if (spokenWords.isEmpty()) return currentIndex

        val tail = if (spokenWords.size > 6) spokenWords.takeLast(6) else spokenWords
        val windowStart = currentIndex
        val windowEnd = min(tokens.size - 1, currentIndex + 28)

        var bestIndex = -1
        var bestScore = 0

        for (candidate in windowStart..windowEnd) {
            val score = scoreCandidate(candidate, tail)
            val distance = candidate - currentIndex
            // Near (0..2 words): 1 word match; Medium skip (3..10): 2 consecutive words; Far jump (11..28): 3 consecutive words
            val minRequired = when {
                distance <= 2 -> 2
                distance <= 10 -> 5
                else -> 8
            }
            if (score >= minRequired && score > bestScore) {
                bestScore = score
                bestIndex = candidate
            }
        }

        if (bestIndex >= currentIndex) {
            val nextTarget = (bestIndex + 1).coerceAtMost(tokens.size - 1)
            if (nextTarget > currentIndex) {
                currentIndex = nextTarget
            }
        }
        return currentIndex
    }

    private fun scoreCandidate(endTokenIdx: Int, tail: List<String>): Int {
        val newestWord = tail.last()
        val endNorm = tokens[endTokenIdx].normalized
        if (!wordsMatch(endNorm, newestWord)) return 0

        var score = 2
        var tIdx = tail.size - 2
        var sIdx = endTokenIdx - 1
        while (tIdx >= 0 && sIdx >= 0) {
            if (wordsMatch(tokens[sIdx].normalized, tail[tIdx])) {
                score += 3
            } else {
                break
            }
            tIdx--
            sIdx--
        }
        return score
    }

    private fun wordsMatch(a: String, b: String): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        if (a.length >= 5 && b.length >= 5) {
            if (a.startsWith(b.take(4)) || b.startsWith(a.take(4))) return true
        }
        if (a.length >= 4 && b.length >= 4) {
            return levenshtein(a, b) <= if (min(a.length, b.length) >= 6) 2 else 1
        }
        return false
    }

    private fun levenshtein(a: String, b: String): Int {
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            curr.copyInto(prev)
        }
        return prev[b.length]
    }

    companion object {
        fun normalize(word: String): String =
            word.lowercase(Locale.getDefault()).replace(Regex("[^a-z0-9']"), "")
    }
}

class VoiceFollowEngine(
    context: Context,
    private val onPartialWords: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionGen = AtomicInteger(0)

    @Volatile
    private var voskRecognizer: Recognizer? = null

    @Volatile
    private var isActive = false

    @Volatile
    private var lastPartialText = ""

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening

    private val _statusText = MutableStateFlow("Ready")
    val statusText: StateFlow<String> = _statusText

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel

    private val micRecorder = SharedMicRecorder { pcm, length, rms ->
        _rmsLevel.value = rms
        if (!isActive) return@SharedMicRecorder
        val rec = voskRecognizer ?: return@SharedMicRecorder
        val expectedGen = sessionGen.get()
        val isFinal = rec.acceptWaveForm(pcm, length)
        val rawJson = if (isFinal) rec.result else rec.partialResult
        val text = extractText(rawJson, if (isFinal) "text" else "partial")
        if (text.isNotBlank() && text != lastPartialText) {
            lastPartialText = text
            if (expectedGen == sessionGen.get()) {
                mainHandler.post {
                    if (expectedGen == sessionGen.get() && isActive) {
                        _statusText.value = "Listening"
                        onPartialWords(text)
                    }
                }
            }
        }
    }

    fun start() {
        val gen = sessionGen.incrementAndGet()
        isActive = true
        lastPartialText = ""
        _statusText.value = "Loading voice..."
        Thread({
            val model = getOrLoadModel(appContext)
            if (model == null) {
                mainHandler.post {
                    if (gen == sessionGen.get()) {
                        _statusText.value = "Voice model error"
                    }
                }
                return@Thread
            }
            if (gen != sessionGen.get() || !isActive) return@Thread
            runCatching {
                voskRecognizer?.close()
                voskRecognizer = Recognizer(model, SharedMicRecorder.SAMPLE_RATE.toFloat())
            }
            micRecorder.start()
            mainHandler.post {
                if (gen == sessionGen.get() && isActive) {
                    _isListening.value = true
                    _statusText.value = "Offline Ready"
                }
            }
        }, "CueVoskInitThread").start()
    }

    fun startAudioRecording(outputFile: File) {
        micRecorder.startAudioRecording(outputFile)
    }

    fun stopAudioRecordingAndAwait(timeoutMs: Long = 2000L) {
        micRecorder.stopAudioRecordingAndAwait(timeoutMs)
    }

    fun resetSession() {
        sessionGen.incrementAndGet()
        lastPartialText = ""
        runCatching { voskRecognizer?.reset() }
        if (!isActive) {
            _statusText.value = "Ready"
        }
    }

    fun stop() {
        sessionGen.incrementAndGet()
        isActive = false
        lastPartialText = ""
        _isListening.value = false
        _rmsLevel.value = 0f
        _statusText.value = "Paused"
        micRecorder.stop()
        runCatching { voskRecognizer?.close() }
        voskRecognizer = null
    }

    private fun extractText(json: String, field: String): String =
        runCatching { JSONObject(json).optString(field, "").trim() }.getOrDefault("")

    companion object {
        @Volatile
        private var cachedModel: Model? = null
        private val modelLock = Any()

        private const val MODEL_DIR_NAME = "model-en-us"
        private const val READY_MARKER = ".ready"

        private fun getOrLoadModel(context: Context): Model? {
            cachedModel?.let { return it }
            synchronized(modelLock) {
                cachedModel?.let { return it }
                return runCatching {
                    val targetDir = File(context.filesDir, MODEL_DIR_NAME)
                    val marker = File(targetDir, READY_MARKER)
                    if (!marker.exists()) {
                        targetDir.deleteRecursively()
                        copyAssetFolder(context, MODEL_DIR_NAME, targetDir)
                        marker.createNewFile()
                    }
                    Model(targetDir.absolutePath).also { cachedModel = it }
                }.getOrNull()
            }
        }

        private fun copyAssetFolder(context: Context, assetPath: String, targetDir: File) {
            val entries = context.assets.list(assetPath) ?: return
            if (entries.isEmpty()) {
                targetDir.parentFile?.mkdirs()
                context.assets.open(assetPath).use { input ->
                    FileOutputStream(targetDir).use { output -> input.copyTo(output) }
                }
            } else {
                targetDir.mkdirs()
                for (entry in entries) {
                    copyAssetFolder(context, "$assetPath/$entry", File(targetDir, entry))
                }
            }
        }
    }
}
