package com.tapcounter.tc.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tapcounter.tc.domain.Metrics
import com.tapcounter.tc.domain.StabilityLevel
import com.tapcounter.tc.domain.UniformityStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

enum class ThemeMode { System, Light, Dark }

private val Context.dataStore by preferencesDataStore(name = "tc_settings")

/**
 * 主题偏好（DataStore 持久化）+ 可选 JSON 导出。
 * 触感开关同样持久化。
 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val HAPTIC = booleanPreferencesKey("haptic_enabled")
    }

    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
        when (prefs[Keys.THEME]) {
            "light" -> ThemeMode.Light
            "dark" -> ThemeMode.Dark
            else -> ThemeMode.System
        }
    }

    val hapticEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.HAPTIC] ?: true
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.THEME] = when (mode) {
                ThemeMode.System -> "system"
                ThemeMode.Light -> "light"
                ThemeMode.Dark -> "dark"
            }
        }
    }

    suspend fun setHapticEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[Keys.HAPTIC] = enabled }
    }

    /** 将当前度量导出为 JSON 文件（用户可选保存）。 */
    fun saveMetricsJson(metrics: Metrics): java.io.File {
        val json = JSONObject().apply {
            put("tapCount", metrics.tapCount)
            put("instantBpm", metrics.instantBpm ?: JSONObject.NULL)
            put("last16Bpm", metrics.last16Bpm ?: JSONObject.NULL)
            put("last16Taps", metrics.last16Taps)
            put("last32Bpm", metrics.last32Bpm ?: JSONObject.NULL)
            put("last32Taps", metrics.last32Taps)
            put("cv16", metrics.uniformity16.cv ?: JSONObject.NULL)
            put("cv32", metrics.uniformity32.cv ?: JSONObject.NULL)
            put("std16Ms", metrics.uniformity16.stdMs ?: JSONObject.NULL)
            put("std32Ms", metrics.uniformity32.stdMs ?: JSONObject.NULL)
            put("score16", metrics.uniformity16.score ?: JSONObject.NULL)
            put("score32", metrics.uniformity32.score ?: JSONObject.NULL)
            put("level16", metrics.uniformity16.level.name)
            put("level32", metrics.uniformity32.level.name)
            put("isEnded", metrics.isEnded)
            put("savedAtMs", System.currentTimeMillis())
        }
        val dir = java.io.File(context.filesDir, "exports").apply { mkdirs() }
        val file = java.io.File(dir, "tc_metrics_${System.currentTimeMillis()}.json")
        file.writeText(json.toString(2))
        return file
    }

    companion object {
        fun levelNameRes(level: StabilityLevel): Int = when (level) {
            StabilityLevel.VerySteady -> com.tapcounter.tc.R.string.stability_very_steady
            StabilityLevel.Steady -> com.tapcounter.tc.R.string.stability_steady
            StabilityLevel.Average -> com.tapcounter.tc.R.string.stability_average
            StabilityLevel.Unsteady -> com.tapcounter.tc.R.string.stability_unsteady
        }
    }
}
