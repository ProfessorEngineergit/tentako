package io.github.professorengineergit.tentako.features.issues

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
    private const val LONGEST_SIDE = 4096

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

    fun sample(width: Int, height: Int): Int {
        var by = 1
        while (maxOf(width, height) / by > LONGEST_SIDE) by *= 2
        return by
    }
}

/** goes on over a rotation */
internal class AttachModel : ViewModel() {
    /** number of the file on its way, and how many there are */
    var progress by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    var problem by mutableStateOf<Problem?>(null)
    var done by mutableStateOf<List<String>>(emptyList())
    private var job: Job? = null

    fun send(repository: String, uris: List<Uri>) {
        if (uris.isEmpty() || progress != null) return
        if (AppGraph.session.demo) return Snacks.show(Snack(R.string.repos_demo_not_sent))
        progress = 1 to uris.size
        job = viewModelScope.launch {
            val folder = File(AppGraph.context.cacheDir, "attach-" + UUID.randomUUID())
            val links = mutableListOf<String>()
            try {
                val target = Attachments.target(repository)
                uris.forEachIndexed { i, uri ->
                    progress = i + 1 to uris.size
                    val ready = withContext(Dispatchers.IO) { folder.mkdirs(); Attachments.prepare(AppGraph.context, uri, folder) }
                    links += Attachments.markdown(ready.name, ready.type, AppGraph.api.attach(target.id, ready.name, ready.type, ready.file))
                    withContext(Dispatchers.IO) { ready.file.delete() }
                }
                target.own?.let { Snacks.show(Snack(R.string.attach_through, listOf(it))) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Attachments.Refused) {
                problem = e.problem
            } catch (e: Exception) {
                problem = if (e is GitHubException && e.code in setOf(403, 404)) Problem(R.string.attach_no_place) else e.problem(AppGraph.context)
            } finally {
                folder.deleteRecursively()
                done = done + links
                progress = null
            }
        }
    }

    fun cancel() { job?.cancel() }
}

/** pictures and videos go up from here, anything else only on the website */
@Composable
internal fun AttachButton(repository: String, text: String, edit: ((TextFieldValue) -> TextFieldValue) -> Unit, onWeb: (() -> Unit)?) {
    val key = rememberSaveable { UUID.randomUUID().toString() }
    val model: AttachModel = viewModel(key = "attach:$key") { AttachModel() }
    var menu by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { model.send(repository, it) }
    val leave = {
        copyForWeb(text)
        onWeb?.invoke()
    }
    LaunchedEffect(model.done) {
        if (model.done.isEmpty()) return@LaunchedEffect
        val added = model.done
        edit { it.placed(added) }
        model.done = emptyList()
    }
    Box {
        IconButton(onClick = { menu = true }) { Icon(TentakoIcons.Attach, stringResource(R.string.attach), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (!Hosts.enterprise) DropdownMenuItem(text = { Text(stringResource(R.string.attach_media)) }, onClick = {
                menu = false
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            })
            DropdownMenuItem(text = { Text(stringResource(R.string.attach_link)) }, onClick = {
                menu = false
                edit { it.marked(Mark.LINK) }
            })
            if (onWeb != null) DropdownMenuItem(text = { Text(stringResource(R.string.attach_other)) }, onClick = { menu = false; leave() })
        }
    }
    model.progress?.let { (at, of) ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.attach_title)) },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Text(stringResource(R.string.attach_busy, at, of))
                }
            },
            confirmButton = { TextButton(onClick = model::cancel) { Text(stringResource(R.string.cancel)) } },
        )
    }
    model.problem?.let { problem ->
        AlertDialog(
            onDismissRequest = { model.problem = null },
            title = { Text(stringResource(R.string.attach_title)) },
            text = { Text(problem.message()) },
            confirmButton = {
                if (onWeb != null) TextButton(onClick = { model.problem = null; leave() }) { Text(stringResource(R.string.attach_on_web)) }
                else TextButton(onClick = { model.problem = null }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = if (onWeb == null) null else ({ TextButton(onClick = { model.problem = null }) { Text(stringResource(R.string.cancel)) } }),
        )
    }
}
