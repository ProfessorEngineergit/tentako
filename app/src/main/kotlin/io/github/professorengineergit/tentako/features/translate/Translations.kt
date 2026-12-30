package io.github.professorengineergit.tentako.features.translate

import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** what is shown translated right now. Kept until the app is closed, so a comment stays translated when it scrolls away */
object Translations {
    data class Key(val text: String, val into: String)

    private class Entry(val text: String, val title: Pair<String, String>?)

    private val done = object : LinkedHashMap<Key, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Entry>) = size > 100
    }
    private val shown = mutableStateMapOf<Key, String>()
    private val titles = mutableStateMapOf<Key, String>()
    private val working = mutableStateMapOf<Key, Job>()

    /** a comment that scrolls back in must not jump */
    internal val foreign = android.util.LruCache<Key, Boolean>(500)

    fun of(key: Key): String? = shown[key]
    fun title(key: Key): String? = titles[key]
    fun busy(key: Key): Boolean = key in working

    fun original(key: Key, title: String?) {
        working.remove(key)?.cancel()
        shown -= key
        if (title != null) titles -= Key(title, key.into)
    }

    private fun show(key: Key, entry: Entry) {
        shown[key] = entry.text
        entry.title?.let { (from, to) -> titles[Key(from, key.into)] = to }
    }

    fun translate(key: Key, title: String?, breaks: Boolean) {
        if (key in working) return
        done[key]?.takeIf { title == null || it.title?.first == title }?.let { return show(key, it) }
        working[key] = AppGraph.scope.launch(Dispatchers.Main) {
            try {
                val entry = withContext(Dispatchers.Default) { work(key, title, breaks) }
                done[key] = entry
                show(key, entry)
            } catch (e: CancellationException) {
                throw e
            } catch (e: TranslationFailed) {
                Snacks.show(message(e))
            } catch (_: Exception) {
                Snacks.show(Snack(R.string.translate_failed))
            } finally {
                if (working[key] === coroutineContext[Job]) working -= key
            }
        }
    }

    private suspend fun work(key: Key, title: String?, breaks: Boolean): Entry {
        val pieces = MarkdownPieces.of(key.text, breaks)
        val head = title?.let { MarkdownPieces.of(it, breaks = true) }
        val texts = head?.texts.orEmpty() + pieces.texts
        val from = Translators.languageOf(texts.joinToString("\n"))
        if (from == key.into) throw TranslationFailed(TranslationFailed.Reason.SAME)
        val answers = Translators.translate(texts, from, key.into)
        val cut = head?.texts?.size ?: 0

        suspend fun built(of: MarkdownPieces, translated: List<String>): String {
            val broken = of.broken(translated)
            if (broken.isEmpty()) return of.build(translated)
            val again = Translators.translate(broken.values.flatten(), from, key.into).iterator()
            return of.build(translated, broken.mapValues { (_, bits) -> bits.map { again.next() } })
        }
        val text = built(pieces, answers.drop(cut))
        return Entry(HeadingLinks.repair(key.text, text), if (head != null) title to built(head, answers.take(cut)) else null)
    }

    internal fun message(e: TranslationFailed): Snack = when (e.reason) {
        TranslationFailed.Reason.NO_LANGUAGE -> Snack(R.string.translate_no_language)
        TranslationFailed.Reason.SAME -> Snack(R.string.translate_same)
        TranslationFailed.Reason.NOT_LOADED -> e.language?.let { Snack(R.string.translate_not_loaded, listOf(it)) } ?: Snack(R.string.translate_failed)
        TranslationFailed.Reason.UNREACHABLE -> Snack(R.string.translate_unreachable, action = R.string.translate_open) { Translators.openOffline(AppGraph.context) }
        TranslationFailed.Reason.FAILED -> e.why?.let { Snack(R.string.translate_failed_why, listOf(it)) } ?: Snack(R.string.translate_failed)
    }
}

@Composable
fun translationKey(text: String): Translations.Key =
    Translations.Key(text, Translators.target(LocalSettings.current.translateInto, LocalConfiguration.current.locales[0]))

/** a title that is translated together with the text below it */
@Composable
fun translatedTitle(title: String): String = if (!LocalSettings.current.translate) title else Translations.title(translationKey(title)) ?: title

/** "Translate", later "Show original". Not there when the text is in the reader's language already */
@Composable
fun TranslateLine(text: String, title: String?, breaks: Boolean, modifier: Modifier = Modifier) {
    val key = translationKey(text)
    val foreign by produceState(Translations.foreign[key] ?: false, key) {
        if (Translations.foreign[key] != null) return@produceState
        val words = withContext(Dispatchers.Default) { MarkdownPieces.of(text, breaks).texts }
        value = words.isNotEmpty() && Translators.languageOf(words.joinToString("\n")) != key.into
        Translations.foreign.put(key, value)
    }
    if (!foreign) return
    val context = LocalContext.current
    val setting = LocalSettings.current.translateWith
    val translated = Translations.of(key) != null
    val busy = Translations.busy(key)
    var asking by remember { mutableStateOf(false) }
    fun start(app: Translator) {
        if (app.inPlace) Translations.translate(key, title, breaks)
        else if (!Translators.open(context, app, listOfNotNull(title.takeIf { it != text }, text).joinToString("\n\n"))) Snacks.show(Snack(R.string.translate_not_opened, listOf(app.label)))
    }
    if (asking) TranslatorDialog({ asking = false }) { app ->
        asking = false
        AppGraph.settings.update { it.copy(translateWith = app.packageName) }
        start(app)
    }
    Row(modifier.offset(x = (-12).dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(
            onClick = {
                if (translated || busy) return@TextButton Translations.original(key, title)
                Translators.choose(Translators.installed(context), setting)?.let(::start) ?: run { asking = true }
            },
            modifier = Modifier.heightIn(min = 48.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Icon(TentakoIcons.Translate, null, Modifier.size(18.dp))
            Text(
                stringResource(when { busy -> R.string.translate_busy; translated -> R.string.translate_original; else -> R.string.translate_action }),
                Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/** which app translates, asked once */
@Composable
private fun TranslatorDialog(onDismiss: () -> Unit, onChoose: (Translator) -> Unit) {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val apps = remember { Translators.installed(context) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.set_translate_with)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(if (apps.isEmpty()) R.string.translate_no_app else R.string.translate_choose_text))
                Spacer(Modifier.height(8.dp))
                apps.forEach { app ->
                    Text(app.label, Modifier.fillMaxWidth().clip(CircleShape).clickable { onChoose(app) }.padding(vertical = 14.dp, horizontal = 8.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onDismiss(); links.openUri(Translators.OFFLINE_PAGE) }) { Text(stringResource(R.string.translate_get)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
