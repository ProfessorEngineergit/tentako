package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.lazy.LazyListState
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.layout.PaddingValues
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import io.github.professorengineergit.tentako.ui.CodeFont
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.timeText
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** 1-based, inclusive. [age] 1 (newest) to 10 */
data class BlameRange(val start: Int, val end: Int, val age: Int, val sha: String, val headline: String, val author: String, val date: Long)

object BlameSource {
    private val json = Json { ignoreUnknownKeys = true }
    private const val QUERY = "query(\$o: String!, \$n: String!, \$ref: String!, \$path: String!) { repository(owner: \$o, name: \$n) { " +
        "object(expression: \$ref) { ... on Commit { blame(path: \$path) { ranges { startingLine endingLine age " +
        "commit { oid messageHeadline committedDate author { name user { login } } } } } } } } }"

    suspend fun load(repo: String, ref: String, path: String): List<BlameRange> {
        if (AppGraph.session.demo) return demo()
        val (owner, name) = repo.split('/')
        val vars = buildJsonObject { put("o", owner); put("n", name); put("ref", ref); put("path", path) }
        return parse(AppGraph.api.query(QUERY, vars, "repos:blame:$repo:$ref:$path").value)
    }

    fun parse(body: String): List<BlameRange> =
        json.decodeFromString<Response>(body).data?.repository?.`object`?.blame?.ranges.orEmpty().map { r ->
            BlameRange(
                r.startingLine, r.endingLine, r.age, r.commit.oid, r.commit.messageHeadline,
                r.commit.author?.user?.login ?: r.commit.author?.name.orEmpty(),
                runCatching { java.time.Instant.parse(r.commit.committedDate).toEpochMilli() }.getOrDefault(0L),
            )
        }

    private fun demo(): List<BlameRange> {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        return listOf(
            BlameRange(1, 6, 9, "a1b2c3d", "Start the renderer", "coral", now - 400 * day),
            BlameRange(7, 14, 4, "d4e5f6a", "Decode SVG off the main thread", "drift", now - 30 * day),
            BlameRange(15, 999, 1, "b7c8d9e", "Cache decoded images", "tide", now - 2 * day),
        )
    }

    @Serializable private data class User(val login: String? = null)
    @Serializable private data class Author(val name: String? = null, val user: User? = null)
    @Serializable private data class Commit(val oid: String = "", val messageHeadline: String = "", val committedDate: String = "", val author: Author? = null)
    @Serializable private data class Range(val startingLine: Int, val endingLine: Int, val age: Int = 5, val commit: Commit)
    @Serializable private data class BlameDto(val ranges: List<Range> = emptyList())
    @Serializable private data class Obj(val blame: BlameDto? = null)
    @Serializable private data class Repo(val `object`: Obj? = null)
    @Serializable private data class Data(val repository: Repo? = null)
    @Serializable private data class Response(val data: Data? = null)
}

/** which block holds the [line] */
internal fun blockOf(ranges: List<BlameRange>, line: Int): Int = ranges.indexOfLast { it.start <= line }.coerceAtLeast(0)

/** age bar on the left: warm = recent, cool = old, like github.com */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BlameView(repo: String, ref: String, path: String, code: PreparedCode, list: LazyListState,
    /** line to begin with, 0 = where [list] is. [onPlaced] once it is there */
    from: Int, onPlaced: () -> Unit, main: MainViewModel, onDismiss: () -> Unit,
) {
    var ranges by remember { mutableStateOf<List<BlameRange>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(attempt) {
        failed = false
        ranges = try {
            BlameSource.load(repo, ref, path)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
            null
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        io.github.professorengineergit.tentako.ui.DialogBars()
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Column { Text(stringResource(R.string.repos_blame)); Text(path.substringAfterLast('/'), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } },
                )
            },
        ) { padding ->
            val loaded = ranges
            when {
                failed -> Column(Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.repos_blame_failed), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.retry)) }
                }
                loaded == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.LoadingIndicator()
                }
                else -> {
                    val scroll = rememberScrollState()
                    val settings by ReposSettings.state.collectAsStateWithLifecycle()
                    val look = codeColors(settings.theme)
                    val digits = "${code.lines.size}".length
                    val blocks = remember(loaded, code) { loaded.filter { it.start <= code.lines.size } }
                    LaunchedEffect(blocks) {
                        if (from <= 0) return@LaunchedEffect
                        list.scrollToItem(blockOf(blocks, from))
                        onPlaced()
                    }
                    LazyColumn(Modifier.fillMaxSize().underBars(padding), list, contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 24.dp)) {
                        items(blocks, key = { it.start }) { range ->
                            BlameBlock(range, code, digits, settings, look, scroll) { main.openLink("${Hosts.web}/$repo/commit/${range.sha}") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BlameBlock(range: BlameRange, code: PreparedCode, digits: Int, settings: CodeSettings, look: CodeColors, scroll: androidx.compose.foundation.ScrollState, onCommit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    // 1 = newest: tertiary (warm) -> outline (cool)
    val ageColor = lerp(colors.tertiary, colors.outlineVariant, ((range.age - 1) / 9f).coerceIn(0f, 1f))
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onCommit).background(colors.surfaceContainer).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).background(ageColor, RoundedCornerShape(4.dp)))
            Text(
                Emoji.replace(range.headline), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp).weight(1f),
            )
            Text(
                "${range.author} · ${timeText(range.date)}", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
                maxLines = 1, modifier = Modifier.padding(start = 8.dp),
            )
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(look.background)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(ageColor))
            val style = TextStyle(fontFamily = CodeFont, fontSize = settings.fontSize.sp, lineHeight = (settings.fontSize * 1.45f).sp, color = look.text)
            // the numbers stay put when the code moves sideways. A text can only be so high, so a long block has several
            val parts = remember(range, code, look) { (range.start - 1 until minOf(range.end, code.lines.size)).chunked(PART).map { part -> part to coloured(code, part, look) } }
            Column(Modifier.padding(start = 6.dp, end = 10.dp)) {
                parts.forEach { (part, _) -> Text(part.joinToString("\n") { "${it + 1}".padStart(digits) }, style = style.copy(color = look.lineNumber), softWrap = false) }
            }
            Column(Modifier.weight(1f).horizontalScroll(scroll)) {
                parts.forEach { (_, text) -> Text(text, style = style, softWrap = false) }
            }
        }
    }
}

private const val PART = 200

private fun coloured(code: PreparedCode, part: List<Int>, look: CodeColors): AnnotatedString = buildAnnotatedString {
    part.forEachIndexed { n, line ->
        if (n > 0) append('\n')
        val at = length
        append(code.lines[line])
        code.tokens?.getOrNull(line)?.forEach { t -> addStyle(look.of(t.type), at + t.start, minOf(at + t.end, length)) }
    }
}
