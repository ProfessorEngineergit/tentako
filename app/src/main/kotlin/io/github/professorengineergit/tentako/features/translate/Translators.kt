package io.github.professorengineergit.tentako.features.translate

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.view.textclassifier.TextClassificationManager
import android.view.textclassifier.TextLanguage
import dev.davidv.translator.ErrorType
import dev.davidv.translator.ITranslationCallback
import dev.davidv.translator.ITranslationService
import dev.davidv.translator.TranslationError
import io.github.professorengineergit.tentako.data.AppGraph
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.Locale

/** an app on this phone that translates. [inPlace] = it hands the text back, the others open on top */
data class Translator(val packageName: String, val label: String, val activity: ComponentName? = null, val action: String = "") {
    val inPlace get() = packageName == Translators.OFFLINE
}

/** [why]: what the translator itself says about it */
class TranslationFailed(val reason: Reason, val language: String? = null, val why: String? = null) : Exception() {
    /** UNREACHABLE: it could not be started, or never answered */
    enum class Reason { NO_LANGUAGE, NOT_LOADED, SAME, UNREACHABLE, FAILED }
}

object Translators {
    /** Offline Translator, free software, works on the phone itself */
    const val OFFLINE = "dev.davidv.translator"
    const val OFFLINE_PAGE = "https://f-droid.org/packages/dev.davidv.translator/"

    private const val ACTION_TRANSLATE = "android.intent.action.TRANSLATE"

    /** what Offline Translator can translate into */
    val languages = listOf(
        "bg", "bn", "ca", "cs", "da", "de", "el", "en", "es", "et", "fa", "fi", "fr", "hi", "hr", "hu", "id", "it", "ja", "ko",
        "lt", "lv", "nl", "pl", "pt", "ro", "ru", "sk", "sl", "sr", "sv", "tr", "uk", "vi", "zh",
    )

    /** [chosen] is a setting, empty = the language of the app */
    fun target(chosen: String, app: Locale): String = chosen.ifEmpty { app.language.takeIf { it in languages } ?: "en" }

    fun installed(context: Context): List<Translator> {
        val pm = context.packageManager
        val offline = runCatching { pm.getApplicationInfo(OFFLINE, 0) }.getOrNull()?.takeIf { it.enabled }?.let { Translator(OFFLINE, pm.getApplicationLabel(it).toString()) }
        val others = listOf(ACTION_TRANSLATE, Intent.ACTION_PROCESS_TEXT).flatMap { action ->
            val intent = Intent(action).apply { if (action == Intent.ACTION_PROCESS_TEXT) type = "text/plain" }
            pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo }.filter { it.exported && it.packageName != OFFLINE && it.packageName != context.packageName }
                // anything may offer itself for marked text, search or notes for example
                .filter { action == ACTION_TRANSLATE || translates(it.packageName) }
                .map { Translator(it.packageName, it.applicationInfo.loadLabel(pm).toString(), ComponentName(it.packageName, it.name), action) }
        }
        return listOfNotNull(offline) + others.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    internal fun translates(packageName: String) = listOf("translat", "deepl", "traduct", "uebersetz").any { it in packageName.lowercase() }

    /** null = ask. Only the one that works on the phone itself is taken without asking, the others may send the text away */
    fun choose(installed: List<Translator>, setting: String): Translator? = installed.firstOrNull { it.packageName == setting } ?: installed.firstOrNull { it.inPlace }

    fun openOffline(context: Context) {
        val intent = context.packageManager.getLaunchIntentForPackage(OFFLINE) ?: return
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** false when the app is gone */
    fun open(context: Context, translator: Translator, text: String): Boolean = try {
        // an intent has room for about 500 KB
        val sent = text.take(100_000)
        context.startActivity(
            Intent(translator.action).setComponent(translator.activity).setType("text/plain")
                .putExtra(Intent.EXTRA_PROCESS_TEXT, sent).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true).putExtra(Intent.EXTRA_TEXT, sent),
        )
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    /** two letters, null when the phone isn't sure */
    suspend fun languageOf(text: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || text.count(Char::isLetter) < 12) return null
        return withContext(Dispatchers.Default) {
            runCatching {
                val found = AppGraph.context.getSystemService(TextClassificationManager::class.java).textClassifier.detectLanguage(TextLanguage.Request.Builder(text.take(2_000)).build())
                if (found.localeHypothesisCount == 0) null else found.getLocale(0).let { l -> l.language.takeIf { found.getConfidenceScore(l) >= 0.6f } }
            }.getOrNull()
        }
    }

    /** one text per entry, in the same order */
    suspend fun translate(texts: List<String>, from: String?, to: String): List<String> {
        if (texts.isEmpty()) return texts
        return connected { service ->
            chunks(texts).flatMap { chunk ->
                val lines = service.ask(chunk.joinToString("\n"), from, to).split('\n')
                // a translator that joins or splits lines gets them one at a time
                if (lines.size == chunk.size) lines else chunk.map { service.ask(it, from, to).replace('\n', ' ') }
            }
        }
    }

    internal fun chunks(texts: List<String>, room: Int = 3_000): List<List<String>> {
        val out = mutableListOf<MutableList<String>>()
        var used = 0
        texts.forEach {
            if (out.isEmpty() || used + it.length > room) { out += mutableListOf<String>(); used = 0 }
            out.last() += it
            used += it.length + 1
        }
        return out
    }

    private class Service(val remote: ITranslationService, val gone: CompletableDeferred<String>) {
        suspend fun ask(text: String, from: String?, to: String): String {
            val answer = CompletableDeferred<String>()
            gone.invokeOnCompletion { answer.completeExceptionally(TranslationFailed(TranslationFailed.Reason.UNREACHABLE)) }
            remote.translate(text, from, to, object : ITranslationCallback.Stub() {
                override fun onTranslationResult(translatedText: String?) { answer.complete(translatedText.orEmpty()) }
                override fun onTranslationError(error: TranslationError?) {
                    answer.completeExceptionally(
                        TranslationFailed(
                            when (error?.type) {
                                ErrorType.COULD_NOT_DETECT_LANGUAGE -> TranslationFailed.Reason.NO_LANGUAGE
                                ErrorType.DETECTED_BUT_UNAVAILABLE -> TranslationFailed.Reason.NOT_LOADED
                                else -> TranslationFailed.Reason.FAILED
                            },
                            error?.language, error?.message?.trim()?.ifEmpty { null },
                        ),
                    )
                }
            })
            return withTimeout(60_000) { answer.await() }
        }
    }

    private suspend fun <T> connected(block: suspend (Service) -> T): T {
        val context = AppGraph.context
        val binder = CompletableDeferred<IBinder>()
        val gone = CompletableDeferred<String>()
        val failed = TranslationFailed(TranslationFailed.Reason.UNREACHABLE)
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) { binder.complete(service) }
            override fun onServiceDisconnected(name: ComponentName) { gone.complete("") }
            override fun onBindingDied(name: ComponentName) { gone.complete(""); binder.completeExceptionally(failed) }
            override fun onNullBinding(name: ComponentName) { binder.completeExceptionally(failed) }
        }
        try {
            val intent = Intent("$OFFLINE.ITranslationService").setPackage(OFFLINE)
            if (!context.bindService(intent, connection, Context.BIND_AUTO_CREATE)) throw failed
            return block(Service(ITranslationService.Stub.asInterface(withTimeout(10_000) { binder.await() }), gone))
        } catch (e: TimeoutCancellationException) {
            throw failed
        } catch (e: android.os.RemoteException) {
            throw failed
        } catch (e: SecurityException) {
            throw failed
        } finally {
            runCatching { context.unbindService(connection) }
        }
    }
}
