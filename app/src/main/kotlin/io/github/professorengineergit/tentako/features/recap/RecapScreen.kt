package io.github.professorengineergit.tentako.features.recap

import io.github.professorengineergit.tentako.ui.oneLine
import io.github.professorengineergit.tentako.ui.Problem
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.animation.core.animateDpAsState
import io.github.professorengineergit.tentako.ui.problem
import io.github.professorengineergit.tentako.ui.ToggleRow
import io.github.professorengineergit.tentako.ui.ChoiceRow
import io.github.professorengineergit.tentako.features.repos.fileSize
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.core.GitHubException
import android.net.Uri
import android.os.Build
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.features.people.LoadedBody
import io.github.professorengineergit.tentako.features.people.rememberLoader
import io.github.professorengineergit.tentako.ui.GroupCard
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.NavRow
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.TentakoLoader
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
internal fun RecapScreen(main: MainViewModel) {
    val newest = remember { Recap.year(LocalDate.now()) }
    var year by rememberSaveable { mutableIntStateOf(newest) }
    // null: your own
    var who by rememberSaveable { mutableStateOf<String?>(null) }
    val asked = who
    val context = LocalContext.current
    // out here, so that another year or person keeps them
    val taste = Taste(
        rememberSaveable { mutableStateOf(RecapLook.TILES) }, rememberSaveable { mutableStateOf(RecapTrack.ENTHUSIAST) },
        rememberSaveable { mutableStateOf(RecapTongue.of(context)) }, rememberSaveable { mutableStateOf(true) },
    )
    val loader = rememberLoader("recap:$year:${asked.orEmpty()}") { RecapApi.load(year, asked) }
    ScreenScaffold(if (asked == null) stringResource(R.string.recap_title, year) else "@$asked, $year", main) { padding ->
        LoadedBody(loader, main, Hosts.web, Modifier.underBars(padding)) { recap ->
            Cinema(recap, taste, main, years = (newest downTo minOf(recap.since, newest)).toList(), onYear = { year = it }, onWho = { who = it }, onNewer = { loader.revalidate(true) })
        }
    }
}

private enum class Wish { SHARE, SAVE }

private class Taste(val look: MutableState<RecapLook>, val track: MutableState<RecapTrack>, val tongue: MutableState<RecapTongue>, val names: MutableState<Boolean>)

@Composable
private fun Cinema(recap: Recap, taste: Taste, main: MainViewModel, years: List<Int>, onYear: (Int) -> Unit, onWho: (String?) -> Unit, onNewer: () -> Unit) {
    val context = LocalContext.current
    var look by taste.look
    var track by taste.track
    var tongue by taste.tongue
    var names by taste.names
    var wish by rememberSaveable { mutableStateOf<Wish?>(null) }
    // the video that was asked for, the numbers on screen may move on meanwhile
    var wished by rememberSaveable { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val work by remember { RecapWorker.state(context) }.collectAsStateWithLifecycle(null)
    val making = work?.takeIf { !it.state.isFinished }
    val busy = making != null || asking

    var changes by remember { mutableIntStateOf(0) }
    val videos by produceState(emptyList<RecapVideo>(), work?.state, changes) { value = withContext(Dispatchers.IO) { RecapVideo.all(context) } }
    var watching by remember { mutableStateOf<RecapVideo?>(null) }
    var deleting by remember { mutableStateOf<RecapVideo?>(null) }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri: Uri? ->
        val order = wished?.let { RecapOrder.parse(it, tongue) }
        if (uri != null && order != null) scope.launch { Snacks.show(Snack(if (RecapSharing.copy(context, order, uri)) R.string.recap_saved_there else R.string.recap_failed)) }
    }
    fun fulfil(what: Wish, order: RecapOrder) {
        wish = null
        when {
            what == Wish.SHARE -> RecapSharing.share(context, order)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> scope.launch { Snacks.show(Snack(if (RecapSharing.save(context, order)) R.string.recap_saved else R.string.recap_failed)) }
            else -> { wished = order.key; saver.launch("${order.login}-${order.year}.mp4") }
        }
    }
    fun ask(what: Wish) {
        if (busy) return
        asking = true
        scope.launch {
            // what happened on GitHub since this screen was opened belongs in it
            val fresh = try {
                RecapApi.load(recap.year, recap.login.takeUnless { recap.own }).value
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                recap
            }
            if (fresh != recap) onNewer()
            val order = RecapOrder.of(fresh, look, track, tongue, names)
            if (order.file(context).exists()) fulfil(what, order) else {
                wish = what
                wished = order.key
                RecapWorker.make(context, order)
            }
            asking = false
        }
    }
    LaunchedEffect(work?.id, work?.state) {
        val now = work ?: return@LaunchedEffect
        val what = wish ?: return@LaunchedEffect
        val order = wished?.takeIf { it in now.tags }?.let { RecapOrder.parse(it, tongue) } ?: return@LaunchedEffect
        if (now.state == WorkInfo.State.SUCCEEDED && order.file(context).exists()) fulfil(what, order)
        if (now.state == WorkInfo.State.FAILED) { wish = null; Snacks.show(Snack(R.string.recap_failed)) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { RecapWorker.seen(context) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { RecapWorker.watched = false }
    DisposableEffect(Unit) { onDispose { RecapWorker.watched = false } }

    val shown = remember(recap, names) { recap.shown(names) }
    val picture: @Composable (Modifier) -> Unit = { modifier ->
        if (recap.total > 0) Picture(shown, look, track, tongue, making != null || watching != null, modifier)
        else Text(stringResource(R.string.recap_empty, recap.year), Modifier.padding(32.dp), textAlign = TextAlign.Center)
    }
    val controls: @Composable () -> Unit = {
        if (recap.total > 0) Actions(making, asking, onShare = { ask(Wish.SHARE) }, onSave = { ask(Wish.SAVE) }, onStop = { wish = null; RecapWorker.stop(context) })
        RecapShelf(videos, onOpen = { watching = it }, onDelete = { deleting = it })
        Choices(stringResource(R.string.recap_look), RecapLook.entries, look, !busy, { stringResource(it.title) }) { look = it }
        Choices(stringResource(R.string.recap_track), RecapTrack.entries, track, !busy, { stringResource(it.mood) }) { track = it }
        SectionHeader(stringResource(R.string.recap_adjust))
        GroupCard {
            WhoRow(recap, enabled = !busy, onWho)
            if (years.size > 1) ChoiceRow(stringResource(R.string.recap_year), recap.year, years, { it.toString() }) { if (!busy) onYear(it) }
            ChoiceRow(stringResource(R.string.recap_tongue), tongue, RecapTongue.entries, { it.label }) { if (!busy) tongue = it }
            ToggleRow(stringResource(R.string.recap_names), stringResource(R.string.recap_names_text), names, enabled = !busy) { names = it }
        }
        Text(
            stringResource(R.string.recap_private), Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SectionHeader(stringResource(R.string.recap_credits))
        GroupCard {
            RecapTrack.entries.forEach { t -> NavRow(t.title, stringResource(R.string.recap_credit, t.artist, t.license)) { main.webLink = t.source } }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tall = maxHeight
        if (maxWidth >= 600.dp) Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) { picture(Modifier.fillMaxSize()) }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(listEnd())) { controls() }
        } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(listEnd())) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                picture(Modifier.heightIn(max = tall * 0.66f))
            }
            controls()
        }
    }
    watching?.let { video ->
        RecapViewer(video, onShare = { fulfil(Wish.SHARE, video.order) }, onSave = { watching = null; fulfil(Wish.SAVE, video.order) }, onDelete = { deleting = video }, onClose = { watching = null })
    }
    deleting?.let { video ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.recap_video_delete_title)) },
            text = { Text(stringResource(R.string.recap_video_delete_text, fileSize(context, video.bytes))) },
            confirmButton = {
                TextButton({
                    deleting = null
                    watching = null
                    scope.launch { withContext(Dispatchers.IO) { video.delete() }; changes++ }
                }) { Text(stringResource(R.string.recap_video_delete)) }
            },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** whose year: yours, or anybody with a public profile */
@Composable
private fun WhoRow(recap: Recap, enabled: Boolean, onWho: (String?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    NavRow(stringResource(R.string.recap_who), if (recap.own) stringResource(R.string.recap_who_you) else "@${recap.login}") { if (enabled) open = true }
    if (!open) return
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf(if (recap.own) "" else recap.login) }
    var wrong by remember { mutableStateOf<Problem?>(null) }
    var looking by remember { mutableStateOf(false) }
    val missing = Problem(R.string.recap_who_missing)
    fun take() {
        if (looking) return
        if (text.isBlank()) { open = false; onWho(null); return }
        val login = Recap.login(text) ?: run { wrong = missing; return }
        looking = true
        scope.launch {
            try {
                val found = RecapApi.load(recap.year, login).value.login
                open = false
                onWho(found.takeUnless { it.equals(AppGraph.session.account?.let(Session::loginOf), ignoreCase = true) })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val gone = e is GitHubException && (e.code == 404 || e.code == 200)
                wrong = if (gone) missing else e.problem(context)
            } finally {
                looking = false
            }
        }
    }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.recap_who_title)) },
        text = {
            OutlinedTextField(
                text, { text = it.oneLine(); wrong = null }, Modifier.fillMaxWidth(), singleLine = true, isError = wrong != null, prefix = { Text("@") },
                label = { Text(stringResource(R.string.recap_who_field)) }, supportingText = { Text(wrong?.message() ?: stringResource(R.string.recap_who_text)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions { take() },
            )
        },
        confirmButton = { TextButton({ take() }, enabled = !looking) { Text(stringResource(R.string.recap_who_make)) } },
        dismissButton = { TextButton({ open = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Picture(recap: Recap, look: RecapLook, track: RecapTrack, tongue: RecapTongue, busy: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val still = LocalSettings.current.motion == MotionLevel.OFF
    // the picture of the account first, or the video would start twice
    val avatar by produceState<Result<android.graphics.Bitmap?>?>(null, recap.avatar) { value = Result.success(RecapApi.avatar(context, recap)) }
    val face = avatar
    Box(modifier.aspectRatio(9f / 16f).clip(RoundedCornerShape(22.dp)).background(Color(0xFF05070D)), contentAlignment = Alignment.Center) {
        if (face == null) TentakoLoader() else {
            val player = remember(recap, look, track, tongue) { RecapPlayer(tongue.context(context), recap, look, track, face.getOrNull(), start = !still && !busy) }
            DisposableEffect(player) { onDispose { player.close() } }
            LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
            LaunchedEffect(busy) { if (busy) player.pause() }
            val view = LocalView.current
            DisposableEffect(player.playing) {
                view.keepScreenOn = player.playing
                onDispose { view.keepScreenOn = false }
            }
            if (player.broken) Text(stringResource(R.string.recap_no_gl), Modifier.padding(24.dp), color = Color.White, textAlign = TextAlign.Center) else {
                val shown by animateFloatAsState(if (player.ready) 1f else 0f, label = "recap")
                androidx.compose.runtime.key(player) {
                    AndroidView({ TextureView(it).apply { surfaceTextureListener = player } }, Modifier.fillMaxSize().alpha(shown))
                }
                if (!player.ready) TentakoLoader()
                Controls(player)
            }
        }
    }
}

@Composable
private fun Controls(player: RecapPlayer) {
    val label = stringResource(if (player.playing) R.string.recap_pause else R.string.recap_play)
    var wide by remember { mutableIntStateOf(1) }
    var dragged by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxSize().onSizeChanged { wide = it.width.coerceAtLeast(1) }
            .clickable(interactionSource = null, indication = null, onClickLabel = label) { player.toggle() }
            .draggable(
                rememberDraggableState { player.seek(player.part + it / wide) }, Orientation.Horizontal, enabled = player.ready,
                onDragStarted = { dragged = true; player.grab() }, onDragStopped = { dragged = false; player.letGo() },
            ),
    ) {
        if (!player.playing && player.ready && !dragged) {
            Box(Modifier.align(Alignment.Center).size(72.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, label, Modifier.size(40.dp), tint = Color.White)
            }
            if (player.part > 0f) IconButton({ player.again() }, Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Outlined.Refresh, stringResource(R.string.recap_again), tint = Color.White)
            }
        }
        val jump = Modifier.pointerInput(player) {
            detectTapGestures { player.grab(); player.seek((it.x - 14.dp.toPx()) / (size.width - 28.dp.toPx())); player.letGo() }
        }
        val thick by animateDpAsState(if (dragged) 8.dp else 3.dp, label = "bar")
        Canvas(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(if (player.ready) jump else Modifier)
                .progressSemantics(player.part).padding(start = 14.dp, end = 14.dp, top = 26.dp, bottom = 10.dp).height(thick),
        ) {
            val round = CornerRadius(size.height / 2)
            drawRoundRect(Color.White.copy(alpha = 0.22f), cornerRadius = round)
            drawRoundRect(Color.White.copy(alpha = 0.85f), size = Size(size.width * player.part, size.height), cornerRadius = round)
        }
    }
}

@Composable
private fun Actions(making: RecapWork?, asking: Boolean, onShare: () -> Unit, onSave: () -> Unit, onStop: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        if (making == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onShare, Modifier.weight(1f), enabled = !asking) {
                Icon(Icons.Filled.Share, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.recap_share))
            }
            FilledTonalButton(onSave, enabled = !asking) { Text(stringResource(R.string.recap_save)) }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.recap_making, making.percent), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.recap_making_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onStop) { Text(stringResource(R.string.cancel)) }
            }
            LinearProgressIndicator({ making.percent / 100f }, Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: String, all: List<T>, chosen: T, enabled: Boolean, name: @Composable (T) -> String, onChoose: (T) -> Unit) {
    SectionHeader(title)
    FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        all.forEach { v -> FilterChip(v == chosen, { onChoose(v) }, { Text(name(v)) }, enabled = enabled || v == chosen) }
    }
}

/** above the profile around New Year, like a notification. [stays]: small in the settings, there it can't be put away */
@Composable
internal fun RecapCard(stays: Boolean = false, onOpen: () -> Unit) {
    val today = remember { LocalDate.now() }
    if (if (stays) !Recap.season(today) else !RecapCardState.shows(today)) return
    val year = Recap.year(today)
    if (stays) GroupCard(Modifier.padding(horizontal = 4.dp)) {
        Row(Modifier.clickable(onClick = onOpen).padding(start = 12.dp, top = 7.dp, bottom = 7.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            YearTiles(year, Modifier.size(width = 30.dp, height = 38.dp).clip(RoundedCornerShape(7.dp)))
            Text(stringResource(R.string.recap_title, year), Modifier.weight(1f).padding(horizontal = 14.dp), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.recap_watch), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    } else GroupCard {
        Row(Modifier.clickable(onClick = onOpen).padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            YearTiles(year, Modifier.size(width = 62.dp, height = 78.dp).clip(RoundedCornerShape(12.dp)))
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(stringResource(R.string.recap_title, year), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.recap_card_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.recap_watch), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            IconButton({ RecapCardState.hide(today) }, Modifier.align(Alignment.Top)) {
                Icon(TentakoIcons.Close, stringResource(R.string.recap_dismiss), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** the year as it stands at the start of the video */
@Composable
private fun YearTiles(year: Int, modifier: Modifier) {
    val digits = remember(year) { year.toString().map { TileFilm.DIGITS[it - '0'] } }
    Canvas(modifier.background(Color(0xFF07090F))) {
        val step = size.width / 13f
        val rows = (size.height / step).toInt() + 1
        val top = (rows - 15) / 2
        for (r in 0 until rows) for (c in 0 until 13) {
            val y = r - top
            val x = c - 1
            val on = x in 0..10 && x != 5 && y in 0..14 && y != 7 && digits[(if (y > 7) 2 else 0) + (if (x > 5) 1 else 0)][y % 8][x % 6] == '#'
            val quiet = (c * 7 + r * 13) % 11
            val color = if (on) Color(0xFF39D353) else if (quiet == 0) Color(0xFF0E4429) else Color(0xFF161B22)
            drawRoundRect(color, Offset(c * step + step * 0.08f, r * step + step * 0.08f), Size(step * 0.84f, step * 0.84f), CornerRadius(step * 0.18f))
        }
    }
}
