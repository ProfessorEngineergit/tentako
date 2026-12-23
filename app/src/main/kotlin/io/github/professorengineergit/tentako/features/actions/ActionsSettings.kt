package io.github.professorengineergit.tentako.features.actions

import android.content.Context
import androidx.core.content.edit
import io.github.professorengineergit.tentako.data.AppGraph
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActionsSettings(
    val logFontSize: Int = 12,
    val wrapLines: Boolean = false,
    val timestamps: Boolean = false,
    /** only if auto refresh is on */
    val autoRefreshSeconds: Int = 15,
    val confirmRerun: Boolean = true,
    /** rest is on the web */
    val maxLogMegabytes: Int = 4,
) {
    companion object {
        val FONT_SIZES = listOf(10, 11, 12, 13, 14, 16, 18)
        val REFRESH_INTERVALS = listOf(15, 30, 60)
        val LOG_SIZES = listOf(2, 4, 8)
    }
}

object ActionsSettingsStore {
    private val prefs by lazy { AppGraph.context.getSharedPreferences("actions_settings", Context.MODE_PRIVATE) }
    private val current by lazy { MutableStateFlow(read()) }
    val state: StateFlow<ActionsSettings> get() = current.asStateFlow()
    val value: ActionsSettings get() = current.value

    fun update(change: (ActionsSettings) -> ActionsSettings) {
        val next = change(current.value)
        current.value = next
        prefs.edit {
            putInt("logFontSize", next.logFontSize)
            putBoolean("wrapLines", next.wrapLines)
            putBoolean("timestamps", next.timestamps)
            putInt("autoRefreshSeconds", next.autoRefreshSeconds)
            putBoolean("confirmRerun", next.confirmRerun)
            putInt("maxLogMegabytes", next.maxLogMegabytes)
        }
    }

    /** after an import replaced them */
    fun reload() {
        current.value = read()
    }

    private fun read(): ActionsSettings {
        val d = ActionsSettings()
        return ActionsSettings(
            logFontSize = prefs.getInt("logFontSize", d.logFontSize).coerceIn(8, 24),
            wrapLines = prefs.getBoolean("wrapLines", d.wrapLines),
            timestamps = prefs.getBoolean("timestamps", d.timestamps),
            autoRefreshSeconds = prefs.getInt("autoRefreshSeconds", d.autoRefreshSeconds).coerceAtLeast(15),
            confirmRerun = prefs.getBoolean("confirmRerun", d.confirmRerun),
            maxLogMegabytes = prefs.getInt("maxLogMegabytes", d.maxLogMegabytes).coerceIn(1, 16),
        )
    }
}
