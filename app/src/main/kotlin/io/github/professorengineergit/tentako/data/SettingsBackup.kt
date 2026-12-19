package io.github.professorengineergit.tentako.data

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** format lives in [SettingsJson] */
object SettingsBackup {
    /** returns the number of values written */
    suspend fun export(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
        val files = SettingsJson.FILES.keys.associateWith { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).all
        }
        val text = SettingsJson.encode(files)
        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: error("cannot write")
        stream.bufferedWriter().use { it.write(text) }
        SettingsJson.select(files).values.sumOf { it.size }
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

    /** Only replaces keys present in [files]. App-wide settings apply now, per-area ones on next start. */
    fun apply(context: Context, files: Map<String, Map<String, Any>>, store: SettingsStore) {
        files.forEach { (name, values) ->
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
    }

    private const val MAX_CHARS = 512 * 1024
}
