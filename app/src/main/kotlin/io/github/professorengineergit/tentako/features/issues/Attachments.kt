package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.data.Session
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.async
import kotlinx.coroutines.Deferred
import androidx.compose.ui.text.input.TextFieldValue
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.problem
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Pictures and videos in a text. GitHub takes them from apps only for repositories one may write to */
internal object Attachments {
    const val MAX_IMAGE = 10L * 1024 * 1024
    const val MAX_VIDEO = 100L * 1024 * 1024
    const val LONGEST_SIDE = 4096

    private val endings = mapOf(
        "image/png" to "png", "image/jpeg" to "jpg", "image/gif" to "gif", "image/webp" to "webp",
        "video/mp4" to "mp4", "video/quicktime" to "mov", "video/webm" to "webm",
    )

    class Refused(val problem: Problem) : Exception()

    /** [own] is set when the file goes through another repository than the one written in */
    data class Target(val id: Long, val own: String? = null)

    @Serializable data class Rights(val push: Boolean = false)
    @Serializable data class Repo(
        val id: Long, @SerialName("full_name") val name: String, val private: Boolean = false, val archived: Boolean = false,
        val permissions: Rights = Rights(),
    )

    /** a file from a private repository must never end up in a public one */
    fun choose(here: Repo, own: List<Repo>): Target? = when {
        here.permissions.push && !here.archived -> Target(here.id)
        here.private -> null
        else -> own.firstOrNull { !it.private && !it.archived && it.permissions.push }?.let { Target(it.id, it.name) }
    }

    suspend fun target(repository: String): Target {
        val json = GitHubApi.decoder
        val here = AppGraph.api.read("/repos/$repository") { json.decodeFromString<Repo>(it) }.value
        val own = if (here.permissions.push || here.private) emptyList()
        else AppGraph.api.read("/user/repos?visibility=public&affiliation=owner&sort=pushed&per_page=30") { json.decodeFromString<List<Repo>>(it) }.value
        return choose(here, own) ?: throw Refused(Problem(R.string.attach_no_place))
    }

    fun markdown(name: String, type: String, url: String): String {
        if (type.startsWith("video/")) return url
        val alt = name.substringBeforeLast('.').replace(Regex("[\\[\\]\\\\\\s.]+"), " ").trim()
        // the photo picker only knows numbers
        return "![${if (alt.any { it.isLetter() }) alt else "image"}]($url)"
    }

    /** a video only plays when it stands alone between empty lines. The second value is where writing goes on */
    fun placed(text: String, at: Int, added: List<String>): Pair<String, Int> {
        val before = text.take(at)
        val head = (if (before.isBlank()) "" else before.trimEnd() + "\n\n") + added.joinToString("\n\n") + "\n\n"
        val rest = text.drop(at).let { if (before.isEmpty() || before.endsWith("\n")) it else it.trimStart(' ') }.trimStart('\n')
        return head + rest to head.length
    }

    fun fileName(name: String, type: String): String =
        name.substringBeforeLast('.').replace(Regex("[\\p{Cntrl}/\\\\:*?\"<>|]+"), "_").trim().take(80).ifEmpty { "file" } + "." + endings.getValue(type)

    class Prepared(val file: File, val name: String, val type: String)

    /** a copy GitHub accepts, without the place a photo was taken at */
    fun prepare(context: Context, uri: Uri, folder: File): Prepared {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0)?.let { n -> name = n } }
        val type = context.contentResolver.getType(uri).orEmpty()
        val video = type.startsWith("video/")
        if (type !in endings && !type.startsWith("image/")) throw Refused(Problem(R.string.attach_unsupported, name))
        val file = File(folder, UUID.randomUUID().toString())
        val input = context.contentResolver.openInputStream(uri) ?: throw Refused(Problem(R.string.attach_unreadable, name))
        if (!input.use { copy(it, file, MAX_VIDEO) }) throw Refused(Problem(R.string.attach_too_large, name))
        if (video) return Prepared(file, fileName(name, type), type)
        if (type in endings && (file.length() <= MAX_IMAGE || type == "image/gif")) {
            if (file.length() > MAX_IMAGE) throw Refused(Problem(R.string.attach_too_large, name))
            if (type == "image/jpeg") forgetPlace(file)
            return Prepared(file, fileName(name, type), type)
        }
        val smaller = File(folder, UUID.randomUUID().toString())
        val kind = runCatching { redraw(file, smaller) }.getOrNull() ?: throw Refused(Problem(R.string.attach_unsupported, name))
        file.delete()
        if (smaller.length() > MAX_IMAGE) throw Refused(Problem(R.string.attach_too_large, name))
        return Prepared(smaller, fileName(name, kind), kind)
    }

    private fun copy(input: InputStream, to: File, max: Long): Boolean = to.outputStream().use { out ->
        val buffer = ByteArray(64 * 1024)
        var sum = 0L
        var n = input.read(buffer)
        while (n >= 0 && sum <= max) {
            sum += n
            out.write(buffer, 0, n)
            n = input.read(buffer)
        }
        sum <= max
    }

    private fun forgetPlace(file: File) {
        runCatching {
            val exif = ExifInterface(file.path)
            val place = listOf(
                ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
                ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
                ExifInterface.TAG_GPS_PROCESSING_METHOD,
            ).filter { exif.getAttribute(it) != null }
            if (place.isEmpty()) return
            place.forEach { exif.setAttribute(it, null) }
            exif.saveAttributes()
        }
    }

    /** HEIC, or more than GitHub takes */
    private fun redraw(from: File, to: File): String {
        var turned: String? = null
        val bitmap = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(from)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize(sample(info.size.width, info.size.height))
        } else {
            turned = ExifInterface(from.path).getAttribute(ExifInterface.TAG_ORIENTATION)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(from.path, bounds)
            BitmapFactory.decodeFile(from.path, BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth, bounds.outHeight) })
        }
        val clear = bitmap.hasAlpha()
        @Suppress("DEPRECATION")
        to.outputStream().use { bitmap.compress(if (clear) Bitmap.CompressFormat.WEBP else Bitmap.CompressFormat.JPEG, 88, it) }
        bitmap.recycle()
        if (!clear && turned != null) ExifInterface(to.path).apply { setAttribute(ExifInterface.TAG_ORIENTATION, turned) }.saveAttributes()
        return if (clear) "image/webp" else "image/jpeg"
    }

    fun sample(width: Int, height: Int, longest: Int = LONGEST_SIDE): Int {
        var by = 1
        while (maxOf(width, height) / by > longest) by *= 2
        return by
    }
}

/** goes on over a rotation */
internal class AttachModel(private val target: suspend (String) -> Attachments.Target = Attachments::target) : ViewModel() {
    /** number of the file on its way, and how many there are */
    var progress by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    var problem by mutableStateOf<Problem?>(null)
    var done by mutableStateOf<List<String>>(emptyList())
    /** the picker may open */
    var ready by mutableStateOf(false)
    var checking by mutableStateOf(false)
        private set

    /** picked, but not gone up yet: there may be something to black out */
    var marking by mutableStateOf<List<Uri>>(emptyList())
        private set
    var marks by mutableStateOf<Map<Uri, List<PictureMark>>>(emptyMap())
    private var place: Deferred<Result<Attachments.Target>>? = null
    private var job: Job? = null

    /** already while the menu is open, then the picker rarely has to wait */
    fun ask(repository: String) {
        if (place?.isActive != true) place = viewModelScope.async { runCatching { target(repository) } }
    }

    /** nobody should look for a picture first and hear afterwards that it cannot go up */
    fun pick(repository: String) {
        if (checking || progress != null) return
        checking = true
        job = viewModelScope.launch {
            try {
                if (place == null) ask(repository)
                place?.await()?.getOrThrow()
                ready = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = why(e)
            } finally {
                checking = false
            }
        }
    }

    private fun why(e: Exception): Problem = when {
        e is Attachments.Refused -> e.problem
        e is GitHubException && e.code in setOf(403, 404) -> Problem(R.string.attach_no_place)
        else -> e.problem(AppGraph.context)
    }

    fun offer(uris: List<Uri>) {
        marks = emptyMap()
        marking = uris
    }

    fun drop() = offer(emptyList())

    fun send(repository: String) {
        val uris = marking
        val drawn = marks
        drop()
        send(repository, uris, drawn)
    }

    fun send(repository: String, uris: List<Uri>, drawn: Map<Uri, List<PictureMark>> = emptyMap()) {
        if (uris.isEmpty() || progress != null) return
        progress = 1 to uris.size
        job = viewModelScope.launch {
            val folder = File(AppGraph.context.cacheDir, "attach-" + UUID.randomUUID())
            val links = mutableListOf<String>()
            try {
                val target = place?.await()?.getOrThrow() ?: target(repository)
                uris.forEachIndexed { i, uri ->
                    progress = i + 1 to uris.size
                    val ready = withContext(Dispatchers.IO) { folder.mkdirs(); marked(uri, folder, drawn[uri].orEmpty()) }
                    links += Attachments.markdown(ready.name, ready.type, AppGraph.api.attach(target.id, ready.name, ready.type, ready.file))
                    withContext(Dispatchers.IO) { ready.file.delete() }
                }
                target.own?.let { Snacks.show(Snack(R.string.attach_through, listOf(it))) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = why(e)
                // the work with the pencil must not be for nothing, the website takes the picture from the photos
                if (problem?.text == R.string.attach_no_place && kept(uris, folder, drawn)) problem = Problem(R.string.attach_no_place_kept)
            } finally {
                folder.deleteRecursively()
                done = done + links
                progress = null
            }
        }
    }

    private fun marked(uri: Uri, folder: File, drawn: List<PictureMark>): Attachments.Prepared {
        val ready = Attachments.prepare(AppGraph.context, uri, folder)
        if (drawn.isEmpty()) return ready
        return try {
            Marks.burn(ready.file, folder, drawn, png = ready.type == "image/png", ready.name)
        } catch (_: Exception) {
            // never the picture without its marks
            throw Attachments.Refused(Problem(R.string.attach_unreadable, ready.name))
        } finally {
            ready.file.delete()
        }
    }

    private suspend fun kept(uris: List<Uri>, folder: File, drawn: Map<Uri, List<PictureMark>>): Boolean = withContext(Dispatchers.IO) {
        folder.mkdirs()
        uris.filter { !drawn[it].isNullOrEmpty() }.map { uri -> runCatching { Marks.keep(AppGraph.context, marked(uri, folder, drawn.getValue(uri))) }.getOrDefault(false) }.let { all -> all.isNotEmpty() && all.all { it } }
    }

    fun cancel() { job?.cancel() }
}

/** pictures and videos go up from here, anything else only on the website */
@Composable
internal fun AttachButton(repository: String, text: String, edit: ((TextFieldValue) -> TextFieldValue) -> Unit, onWeb: (() -> Unit)?) {
    val key = rememberSaveable { UUID.randomUUID().toString() }
    AttachButton(viewModel(key = "attach:$key") { AttachModel() }, repository, text, edit, demo = AppGraph.session.demo, onWeb)
}

@Composable
internal fun AttachButton(model: AttachModel, repository: String, text: String, edit: ((TextFieldValue) -> TextFieldValue) -> Unit, demo: Boolean, onWeb: (() -> Unit)?) {
    var menu by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10), model::offer)
    val leave: () -> Unit = {
        copyForWeb(text)
        onWeb?.invoke()
    }
    LaunchedEffect(model.ready) {
        if (!model.ready) return@LaunchedEffect
        model.ready = false
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
    }
    LaunchedEffect(model.done) {
        if (model.done.isEmpty()) return@LaunchedEffect
        val added = model.done
        edit { it.placed(added) }
        model.done = emptyList()
    }
    Box {
        IconButton(onClick = { menu = true; if (!demo && !Hosts.enterprise) model.ask(repository) }) { Icon(TentakoIcons.Attach, stringResource(R.string.attach), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (!Hosts.enterprise) DropdownMenuItem(text = { Text(stringResource(R.string.attach_media)) }, onClick = {
                menu = false
                if (demo) model.problem = Problem(R.string.repos_demo_not_sent) else model.pick(repository)
            })
            DropdownMenuItem(text = { Text(stringResource(R.string.attach_link)) }, onClick = {
                menu = false
                edit { it.marked(Mark.LINK) }
            })
            if (onWeb != null) DropdownMenuItem(text = { Text(stringResource(R.string.attach_other)) }, onClick = { menu = false; leave() })
        }
    }
    AttachProgress(model, repository, demo, if (onWeb == null) null else leave)
}

/** the pencil, what is on its way, and what went wrong */
@Composable
private fun AttachProgress(model: AttachModel, repository: String, demo: Boolean, leave: (() -> Unit)?) {
    if (model.marking.isNotEmpty()) PictureMarker(
        model.marking, model.marks, { uri, marks -> model.marks += uri to marks },
        onSend = { if (demo) { model.drop(); model.problem = Problem(R.string.repos_demo_not_sent) } else model.send(repository) }, onCancel = model::drop,
    )
    val busy = model.progress?.let { (at, of) -> stringResource(R.string.attach_busy, at, of) } ?: if (model.checking) stringResource(R.string.update_checking) else null
    busy?.let { now ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.attach_title)) },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Text(now)
                }
            },
            confirmButton = { TextButton(onClick = model::cancel) { Text(stringResource(R.string.cancel)) } },
        )
    }
    val web = leave != null && !demo
    model.problem?.let { problem ->
        AlertDialog(
            onDismissRequest = { model.problem = null },
            title = { Text(stringResource(R.string.attach_title)) },
            text = { Text(problem.message()) },
            confirmButton = {
                if (web) TextButton(onClick = { model.problem = null; leave?.invoke() }) { Text(stringResource(R.string.attach_on_web)) }
                else TextButton(onClick = { model.problem = null }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = if (!web) null else ({ TextButton(onClick = { model.problem = null }) { Text(stringResource(R.string.cancel)) } }),
        )
    }
}

/** The big way in on a report. Without an account the pictures wait until there is one */
@Composable
internal fun ScreenshotButton(repository: String, text: String, onWeb: () -> Unit, onPlaced: (List<String>) -> Unit) {
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    val guest = session == Session.Kind.GUEST
    val demo = session == Session.Kind.DEMO
    val key = rememberSaveable { UUID.randomUUID().toString() }
    val model = viewModel(key = "screenshot:$key") { AttachModel() }
    val waiting by SharedPictures.waiting.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { if (guest) SharedPictures.waiting.value += it else model.offer(it) }
    val open = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
    LaunchedEffect(waiting, session) {
        if (waiting.isEmpty() || (session != Session.Kind.ACCOUNT && !demo)) return@LaunchedEffect
        model.offer(waiting)
        SharedPictures.waiting.value = emptyList()
    }
    LaunchedEffect(model.ready) {
        if (!model.ready) return@LaunchedEffect
        model.ready = false
        open()
    }
    LaunchedEffect(model.done) {
        if (model.done.isEmpty()) return@LaunchedEffect
        onPlaced(model.done)
        model.done = emptyList()
    }
    OutlinedButton(onClick = { if (guest || demo) open() else model.pick(repository) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Icon(TentakoIcons.Attach, null, Modifier.size(20.dp))
        Text(stringResource(R.string.report_screenshot), Modifier.padding(start = 10.dp))
    }
    if (guest && waiting.isNotEmpty()) Text(pluralStringResource(R.plurals.report_waiting_account, waiting.size, waiting.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    AttachProgress(model, repository, demo) { copyForWeb(text); onWeb() }
}
