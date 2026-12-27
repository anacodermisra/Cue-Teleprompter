package com.anand.cueprompter.data

import java.util.UUID
import kotlin.math.ceil

data class ScriptItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val body: String,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val wordCount: Int
        get() = body.trim().split(Regex("\\s+")).count { it.isNotBlank() }

    val characterCount: Int
        get() = body.length

    fun estimatedSeconds(wpm: Int = 140): Int {
        if (wordCount == 0) return 0
        return ceil(wordCount * 60.0 / wpm.coerceAtLeast(60)).toInt()
    }
}

enum class ScrollMode {
    VOICE_FOLLOW,
    AUTO_SPEED
}

enum class AspectPreset(val label: String) {
    FULL("Full"),
    PORTRAIT_9_16("9:16"),
    LANDSCAPE_16_9("16:9")
}

data class PrompterSettings(
    val scrollMode: ScrollMode = ScrollMode.VOICE_FOLLOW,
    val fontSizeSp: Float = 28f,
    val wpm: Int = 140,
    val overlayOpacity: Float = 0.58f,
    val mirrorHorizontal: Boolean = false,
    val countdownSeconds: Int = 3,
    val aspectPreset: AspectPreset = AspectPreset.PORTRAIT_9_16,
    val showEyeLine: Boolean = true
)
