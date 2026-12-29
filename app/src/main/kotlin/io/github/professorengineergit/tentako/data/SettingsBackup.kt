package io.github.professorengineergit.tentako.data

import io.github.professorengineergit.tentako.ui.SavedReplies
import io.github.professorengineergit.tentako.features.repos.ReposSettings
import io.github.professorengineergit.tentako.features.repos.ReposHistory
import io.github.professorengineergit.tentako.features.pulls.PullsSettings
import io.github.professorengineergit.tentako.features.people.PeopleSettings
import io.github.professorengineergit.tentako.features.issues.IssuesSettings
import io.github.professorengineergit.tentako.features.actions.ActionsSettingsStore
import io.github.professorengineergit.tentako.background.ReleaseWatch
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** format lives in [SettingsJson] */
object SettingsBackup {
    /** returns the number of values written */
    suspend fun export(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
        writeDefaults()
        val files = SettingsJson.FILES.keys.associateWith { name ->
            if (name == SettingsJson.PINS) ReposHistory.pins() else context.getSharedPreferences(name, Context.MODE_PRIVATE).all
        }
        val text = SettingsJson.encode(files)
        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: error("cannot write")
        stream.bufferedWriter().use { it.write(text) }
        SettingsJson.select(files).values.sumOf { it.size }
    }

    /** a store writes all of its values with every change, before the first one its file is empty */
    internal fun writeDefaults() {
        AppGraph.settings.update { it }
        IssuesSettings.update { it }
        PullsSettings.update { it }
        ActionsSettingsStore.update { it }
        ReposSettings.update { it }
        PeopleSettings.update { it }
        ReleaseWatch.update { it }
    }

    /** read-only. Throws [SettingsJson.BadFile] for files that aren't ours */
    suspend fun read(context: Context, uri: Uri): Map<String, Map<String, Any>> = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openInputStream(uri) ?: error("cannot read")
        // real settings files are a few KB
        val text = stream.bufferedReader().use { reader ->
            val out = StringBuilder()
            val buffer = CharArray(8 * 1024)
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                out.appendRange(buffer, 0, count)
                if (out.length > MAX_CHARS) throw SettingsJson.BadFile("too large")
            }
            out.toString()
        }
        SettingsJson.decode(text)
    }

    /** Only replaces keys present in [files], and applies them now. */
    fun apply(context: Context, files: Map<String, Map<String, Any>>, store: SettingsStore) {
        (files - REPLIES - SettingsJson.PINS - SettingsJson.SNOOZES).forEach { (name, values) ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit {
                values.forEach { (key, value) ->
                    when (value) {
                        is Boolean -> putBoolean(key, value)
                        is Int -> putInt(key, value)
                        is Long -> putLong(key, value)
                        is Float -> putFloat(key, value)
                        is String -> putString(key, value)
                        is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                    }
                }
            }
        }
        store.reload()
        // or they would write their old values back over the import with the next change
        IssuesSettings.reload()
        PullsSettings.reload()
        ActionsSettingsStore.reload()
        ReposSettings.reload()
        PeopleSettings.reload()
        ReleaseWatch.reload()
        SavedReplies.bring(files[REPLIES]?.get("own") as? String)
        // these add to what is here, nothing gets unpinned or woken
        ReposHistory.addPins(files[SettingsJson.PINS].orEmpty())
        AppGraph.snoozes.bring(files[SettingsJson.SNOOZES].orEmpty())
    }

    private const val REPLIES = "saved_replies"

    private const val MAX_CHARS = 512 * 1024
}
