package io.github.professorengineergit.tentako.features.recap

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.features.repos.fileSize
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.TentakoIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** the videos that are already made */
@Composable
internal fun RecapShelf(videos: List<RecapVideo>, onOpen: (RecapVideo) -> Unit, onDelete: (RecapVideo) -> Unit) {
    if (videos.isEmpty()) return
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    SectionHeader(stringResource(R.string.recap_videos, fileSize(context, videos.sumOf { it.bytes })))
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(videos, key = { it.order.key }) { video ->
            val name = video.label()
            Column(
                Modifier.width(96.dp).clip(RoundedCornerShape(14.dp)).combinedClickable(
                    onClickLabel = stringResource(R.string.recap_video_open), onLongClickLabel = stringResource(R.string.recap_video_delete),
                    onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onDelete(video) },
                ) { onOpen(video) },
            ) {
                val still by produceState<Bitmap?>(null, video.order.key, video.made) { value = withContext(Dispatchers.IO) { still(video) } }
                Box(Modifier.fillMaxWidth().aspectRatio(9f / 16f).clip(RoundedCornerShape(14.dp)).background(Color(0xFF05070D)), contentAlignment = Alignment.Center) {
                    still?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                Text(name, Modifier.padding(horizontal = 4.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    Text(
        stringResource(R.string.recap_videos_hint), Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun RecapVideo.label(): String {
    val what = "${stringResource(order.look.title)} ${order.year}, ${stringResource(order.track.mood)}"
    return if (order.own) what else "@${order.login}: $what"
}

/** where the year stands in big letters */
private fun still(video: RecapVideo): Bitmap? = runCatching {
    val reader = MediaMetadataRetriever()
    try {
        reader.setDataSource(video.file.path)
        reader.getFrameAtTime((video.order.track.bar * 2.7f * 1_000_000).toLong())?.let { Bitmap.createScaledBitmap(it, 270, 480, true) }
    } finally {
        reader.release()
    }
}.getOrNull()

/** a finished video, full screen */
@Composable
internal fun RecapViewer(video: RecapVideo, onShare: () -> Unit, onSave: () -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var view by remember { mutableStateOf<VideoView?>(null) }
        var playing by remember { mutableStateOf(true) }
        var part by remember { mutableFloatStateOf(0f) }
        var held by remember { mutableStateOf(false) }
        LaunchedEffect(view, held) {
            while (!held) {
                view?.let { if (it.duration > 0) part = it.currentPosition / it.duration.toFloat() }
                delay(60)
            }
        }
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(TentakoIcons.Close, stringResource(R.string.recap_close), tint = Color.White) }
                Text(video.label(), Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onDelete) { Icon(Icons.Outlined.Delete, stringResource(R.string.recap_video_delete), tint = Color.White) }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                AndroidView(
                    { context ->
                        VideoView(context).apply {
                            setOnPreparedListener { it.isLooping = true; start() }
                            setVideoPath(video.file.path)
                            view = this
                        }
                    },
                    Modifier.aspectRatio(9f / 16f, matchHeightConstraintsFirst = true), onRelease = { it.stopPlayback() },
                )
                val label = stringResource(if (playing) R.string.recap_pause else R.string.recap_play)
                Box(
                    Modifier.matchParentSize().clickable(interactionSource = null, indication = null, onClickLabel = label) {
                        view?.run { if (isPlaying) pause() else start(); playing = isPlaying }
                    },
                    contentAlignment = Alignment.Center,
                ) { if (!playing) Icon(Icons.Filled.PlayArrow, label, Modifier.size(64.dp), tint = Color.White) }
            }
            Slider(
                part, { held = true; part = it; view?.run { seekTo((it * duration).toInt()) } }, Modifier.padding(horizontal = 20.dp), onValueChangeFinished = { held = false },
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.25f)),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onShare, Modifier.weight(1f)) {
                    Icon(Icons.Filled.Share, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.recap_share))
                }
                FilledTonalButton(onSave) { Text(stringResource(R.string.recap_save)) }
            }
        }
    }
}
