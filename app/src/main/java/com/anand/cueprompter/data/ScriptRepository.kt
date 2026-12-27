package com.anand.cueprompter.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ScriptRepository(private val context: Context) {

    private val scriptsFile: File
        get() = File(context.filesDir, "cue_scripts.json")

    private val settingsFile: File
        get() = File(context.filesDir, "cue_settings.json")

    suspend fun loadScripts(): List<ScriptItem> = withContext(Dispatchers.IO) {
        if (!scriptsFile.exists()) {
            val defaults = defaultScripts()
            saveScriptsInternal(defaults)
            return@withContext defaults
        }
        runCatching {
            val arr = JSONArray(scriptsFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        ScriptItem(
                            id = obj.getString("id"),
                            title = obj.getString("title"),
                            body = obj.getString("body"),
                            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                        )
                    )
                }
            }.sortedByDescending { it.updatedAt }
        }.getOrElse { emptyList() }
    }

    suspend fun saveScripts(scripts: List<ScriptItem>) = withContext(Dispatchers.IO) {
        saveScriptsInternal(scripts)
    }

    private fun saveScriptsInternal(scripts: List<ScriptItem>) {
        val arr = JSONArray()
        scripts.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("body", item.body)
                    put("updatedAt", item.updatedAt)
                }
            )
        }
        scriptsFile.writeText(arr.toString())
    }

    suspend fun loadSettings(): PrompterSettings = withContext(Dispatchers.IO) {
        if (!settingsFile.exists()) return@withContext PrompterSettings()
        runCatching {
            val obj = JSONObject(settingsFile.readText())
            PrompterSettings(
                scrollMode = ScrollMode.valueOf(obj.optString("scrollMode", ScrollMode.VOICE_FOLLOW.name)),
                fontSizeSp = obj.optDouble("fontSizeSp", 28.0).toFloat(),
                wpm = obj.optInt("wpm", 140),
                overlayOpacity = obj.optDouble("overlayOpacity", 0.58).toFloat(),
                mirrorHorizontal = obj.optBoolean("mirrorHorizontal", false),
                countdownSeconds = obj.optInt("countdownSeconds", 3),
                aspectPreset = AspectPreset.valueOf(obj.optString("aspectPreset", AspectPreset.PORTRAIT_9_16.name)),
                showEyeLine = obj.optBoolean("showEyeLine", true)
            )
        }.getOrElse { PrompterSettings() }
    }

    suspend fun saveSettings(settings: PrompterSettings) = withContext(Dispatchers.IO) {
        val obj = JSONObject().apply {
            put("scrollMode", settings.scrollMode.name)
            put("fontSizeSp", settings.fontSizeSp.toDouble())
            put("wpm", settings.wpm)
            put("overlayOpacity", settings.overlayOpacity.toDouble())
            put("mirrorHorizontal", settings.mirrorHorizontal)
            put("countdownSeconds", settings.countdownSeconds)
            put("aspectPreset", settings.aspectPreset.name)
            put("showEyeLine", settings.showEyeLine)
        }
        settingsFile.writeText(obj.toString())
    }

    private fun defaultScripts(): List<ScriptItem> = listOf(
        ScriptItem(
            title = "Welcome to Cue (Voice-Follow Demo)",
            body = "Most creators hate teleprompters because they scroll too fast or too slow. " +
                "With Cue, the script listens to your voice and moves word by word at your natural pace. " +
                "Pause to take a breath, and the text waits for you. " +
                "Skip a line or improvise, and it catches right back up. " +
                "There are no character limits, no ads, and no subscriptions."
        ),
        ScriptItem(
            title = "60-Second Hook Template",
            body = "Stop scrolling if you record videos on your phone. " +
                "Here is the exact setup I use to film crisp takes in one shot without memorizing a single line. " +
                "First, pin your script right under the front camera lens so your eye line stays natural. " +
                "Second, lock your exposure so the lighting never flickers mid-sentence. " +
                "And third, let voice-follow pacing handle the scroll while you focus on delivery."
        )
    )
}
