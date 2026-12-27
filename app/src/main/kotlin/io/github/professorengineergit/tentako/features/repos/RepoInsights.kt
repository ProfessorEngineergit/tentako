package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.GroupCard
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.problem
import io.github.professorengineergit.tentako.ui.timeText
import io.github.professorengineergit.tentako.core.GitHubLinks
import androidx.compose.runtime.remember
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** dependency, code scanning or secret alert */
data class SecurityAlert(val kind: Kind, val title: String, val detail: String, val severity: String, val url: String, val createdAt: Long) {
    enum class Kind { DEPENDENCY, CODE, SECRET }
}

/** null = refused (not enabled or no access) */
data class SecurityAlerts(val dependencies: List<SecurityAlert>?, val code: List<SecurityAlert>?, val secrets: List<SecurityAlert>?)

/** a number GitHub works out on demand: the first question only starts the count (202, no data) */
sealed interface Stat<out T> {
    data class Known<T>(val value: T) : Stat<T>
    data object Counting : Stat<Nothing>
    data class Failed(val problem: Problem) : Stat<Nothing>
}

/** traffic is null without push access */
data class RepoInsightsData(
    val weeklyCommits: Stat<List<Int>>,
    val views: Traffic?, val clones: Traffic?,
    val contributors: Stat<List<Pair<String, Int>>>,
    val code: Stat<List<CodeWeek>>,
    /** commits for every hour of the week, Sunday first. empty: none */
    val hours: Stat<List<Int>>,
    val sources: List<Visited>, val pages: List<Visited>,
    val pulse: Pulse?,
) {
    val counting get() = listOf(weeklyCommits, contributors, code, hours).any { it == Stat.Counting }
}

data class Traffic(val count: Int, val uniques: Int, val days: List<Pair<LocalDate, Int>>)
data class CodeWeek(val start: LocalDate, val added: Int, val removed: Int)
data class Visited(val name: String, val count: Int, val uniques: Int, val path: String? = null)

/** the last seven days */
data class Pulse(val merged: Int, val proposed: Int, val closed: Int, val opened: Int)

object InsightsSource {
    private val json = Json { ignoreUnknownKeys = true }
    private fun JsonElement?.obj() = this as? JsonObject
    private fun JsonElement?.arr() = this as? JsonArray
    private fun JsonElement?.str() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonElement?.int() = (this as? JsonPrimitive)?.content?.toIntOrNull()
    private fun date(s: String?) = s?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L

    /** null on 403/404: feature off or token can't see it */
    private suspend fun <T> orNull(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: GitHubException) {
        if (e.code == 403 || e.code == 404) null else throw e
    }

    fun dependabot(body: String) = json.parseToJsonElement(body).arr().orEmpty().mapNotNull { a ->
        val o = a.obj() ?: return@mapNotNull null
        val pkg = o["dependency"].obj()?.get("package").obj()
        SecurityAlert(
            SecurityAlert.Kind.DEPENDENCY,
            o["security_advisory"].obj()?.get("summary").str() ?: return@mapNotNull null,
            listOfNotNull(pkg?.get("name").str(), pkg?.get("ecosystem").str()).joinToString(" · "),
            o["security_vulnerability"].obj()?.get("severity").str() ?: o["security_advisory"].obj()?.get("severity").str().orEmpty(),
            o["html_url"].str().orEmpty(), date(o["created_at"].str()),
        )
    }

    fun codeScanning(body: String) = json.parseToJsonElement(body).arr().orEmpty().mapNotNull { a ->
        val o = a.obj() ?: return@mapNotNull null
        val rule = o["rule"].obj()
        SecurityAlert(
            SecurityAlert.Kind.CODE,
            rule?.get("description").str() ?: rule?.get("id").str() ?: return@mapNotNull null,
            o["most_recent_instance"].obj()?.get("location").obj()?.get("path").str().orEmpty(),
            rule?.get("security_severity_level").str() ?: rule?.get("severity").str().orEmpty(),
            o["html_url"].str().orEmpty(), date(o["created_at"].str()),
        )
    }

    fun secrets(body: String) = json.parseToJsonElement(body).arr().orEmpty().mapNotNull { a ->
        val o = a.obj() ?: return@mapNotNull null
        SecurityAlert(
            SecurityAlert.Kind.SECRET,
            o["secret_type_display_name"].str() ?: o["secret_type"].str() ?: return@mapNotNull null,
            "", "high", o["html_url"].str().orEmpty(), date(o["created_at"].str()),
        )
    }

    suspend fun security(repo: String, refresh: Boolean): Loaded<SecurityAlerts> {
        val now = System.currentTimeMillis()
        if (AppGraph.session.demo) {
            return Loaded(SecurityAlerts(
                listOf(SecurityAlert(SecurityAlert.Kind.DEPENDENCY, "Regular expression denial of service in markdown-it", "markdown-it · npm", "medium", Hosts.web, now - 86_400_000L * 3)),
                emptyList(), null,
            ), now, null)
        }
        val api = AppGraph.api
        return coroutineScope {
            val deps = async { orNull { api.read("/repos/$repo/dependabot/alerts?state=open&per_page=100", refresh, parse = ::dependabot) } }
            val code = async { orNull { api.read("/repos/$repo/code-scanning/alerts?state=open&per_page=100", refresh, parse = ::codeScanning) } }
            val secrets = async { orNull { api.read("/repos/$repo/secret-scanning/alerts?state=open&per_page=100", refresh, parse = ::secrets) } }
            joined(SecurityAlerts(deps.await()?.value, code.await()?.value, secrets.await()?.value), listOf(deps.await(), code.await(), secrets.await()))
        }
    }

    /** only as fresh as its oldest part */
    internal fun <T> joined(value: T, parts: List<Loaded<*>?>): Loaded<T> {
        val known = parts.filterNotNull()
        return Loaded(value, known.minOfOrNull { it.fetchedAt } ?: System.currentTimeMillis(), known.firstNotNullOfOrNull { it.stale })
    }

    /** a list is an answer, `{}` or nothing means GitHub is still counting */
    internal fun <T> stat(body: String, parse: (String) -> T): Stat<T> =
        if (body.isNotBlank() && json.parseToJsonElement(body) is JsonArray) Stat.Known(parse(body)) else Stat.Counting

    private suspend fun <T> statOf(block: suspend () -> Loaded<Stat<T>>): Loaded<Stat<T>> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Loaded(Stat.Failed(e.problem(AppGraph.context)), System.currentTimeMillis(), null)
    }

    private suspend fun <T> orNone(block: suspend () -> Loaded<Stat<List<T>>>): Loaded<Stat<List<T>>> = try {
        block()
    } catch (e: GitHubException) {
        if (e.code == 422) Loaded(Stat.Known(emptyList()), System.currentTimeMillis(), null) else throw e
    }

    fun weekly(body: String): List<Int> = json.parseToJsonElement(body).arr().orEmpty().mapNotNull { it.obj()?.get("total").int() }

    fun traffic(body: String): Traffic {
        val o = json.parseToJsonElement(body).obj()
        val days = (o?.get("views") ?: o?.get("clones")).arr().orEmpty().mapNotNull { d ->
            val day = d.obj()?.get("timestamp").str()?.take(10)?.let(LocalDate::parse) ?: return@mapNotNull null
            day to (d.obj()?.get("count").int() ?: 0)
        }
        return Traffic(o?.get("count").int() ?: 0, o?.get("uniques").int() ?: 0, days)
    }

    /** the last year of it */
    fun code(body: String): List<CodeWeek> = json.parseToJsonElement(body).arr().orEmpty().mapNotNull { w ->
        val (at, added, removed) = w.arr()?.takeIf { it.size >= 3 } ?: return@mapNotNull null
        val start = (at as? JsonPrimitive)?.content?.toLongOrNull() ?: return@mapNotNull null
        CodeWeek(Instant.ofEpochSecond(start).atZone(ZoneOffset.UTC).toLocalDate(), added.int() ?: 0, abs(removed.int() ?: 0))
    }.takeLast(52)

    fun hours(body: String): List<Int> {
        val all = IntArray(7 * 24)
        json.parseToJsonElement(body).arr().orEmpty().forEach { h ->
            val (day, hour, n) = h.arr()?.map { it.int() ?: 0 }?.takeIf { it.size >= 3 } ?: return@forEach
            if (day in 0..6 && hour in 0..23) all[day * 24 + hour] = n
        }
        return if (all.any { it > 0 }) all.toList() else emptyList()
    }

    fun visited(body: String): List<Visited> = json.parseToJsonElement(body).arr().orEmpty().mapNotNull { v ->
        val o = v.obj() ?: return@mapNotNull null
        val path = o["path"].str()
        Visited(o["referrer"].str() ?: path?.split('/', limit = 4)?.getOrNull(3)?.let { "/$it" } ?: "/", o["count"].int() ?: 0, o["uniques"].int() ?: 0, path)
    }

    fun pulseOf(body: String): Pulse? {
        val data = json.parseToJsonElement(body).obj()?.get("data").obj() ?: return null
        fun n(key: String) = data[key].obj()?.get("issueCount").int() ?: 0
        return Pulse(n("merged"), n("proposed"), n("closed"), n("opened"))
    }

    private suspend fun pulse(repo: String): Loaded<Pulse?>? {
        if (AppGraph.session.guest || !GitHubLinks.isRepository(repo)) return null
        val since = LocalDate.now().minusDays(7)
        fun count(name: String, what: String) = "$name: search(type: ISSUE, query: \"repo:$repo $what:>=$since\") { issueCount }"
        val query = "query { ${count("merged", "is:pr merged")} ${count("proposed", "is:pr is:open created")} ${count("closed", "is:issue closed")} ${count("opened", "is:issue is:open created")} }"
        return try {
            AppGraph.api.query(query, key = "repos:pulse:$repo").let { Loaded(pulseOf(it.value), it.fetchedAt, it.stale) }
        } catch (_: java.io.IOException) {
            null
        }
    }

    fun contributors(body: String): List<Pair<String, Int>> =
        json.parseToJsonElement(body).arr().orEmpty().mapNotNull { c ->
            val o = c.obj() ?: return@mapNotNull null
            (o["author"].obj()?.get("login").str() ?: return@mapNotNull null) to (o["total"].int() ?: 0)
        }.sortedByDescending { it.second }.take(10)

    internal fun demo(repo: String): RepoInsightsData {
        val weeks = List(52) { i -> ((kotlin.math.sin(i / 5.0) + 1.3) * 9).toInt() + (i % 7) }
        val today = LocalDate.now()
        val hours = List(7 * 24) { i -> val h = i % 24; if (i / 24 in 1..5 && h in 9..18) 3 + i * 7 % 11 else if (h in 19..23) i * 5 % 6 else 0 }
        return RepoInsightsData(
            Stat.Known(weeks), Traffic(1840, 412, List(14) { today.minusDays(13L - it) to 90 + (it * 37 % 80) }), Traffic(96, 31, List(14) { today.minusDays(13L - it) to it * 5 % 12 }),
            Stat.Known(listOf("coral" to 412, "drift" to 188, "tide" to 61)),
            Stat.Known(weeks.mapIndexed { i, n -> CodeWeek(today.minusWeeks(51L - i), n * 90 + i * 37 % 400, n * 40 + i * 53 % 300) }), Stat.Known(hours),
            listOf(Visited("github.com", 614, 120), Visited("Google", 322, 98), Visited("reddit.com", 87, 60)),
            listOf(Visited("/", 903, 301, "/$repo"), Visited("/releases", 260, 118, "/$repo/releases"), Visited("/issues", 144, 52, "/$repo/issues")),
            Pulse(9, 4, 12, 5),
        )
    }

    suspend fun insights(repo: String, refresh: Boolean): Loaded<RepoInsightsData> {
        if (AppGraph.session.demo) return Loaded(demo(repo), System.currentTimeMillis(), null)
        val api = AppGraph.api
        return coroutineScope {
            val weekly = async { statOf { api.read("/repos/$repo/stats/commit_activity", refresh) { stat(it, ::weekly) } } }
            val people = async { statOf { api.read("/repos/$repo/stats/contributors", refresh) { stat(it, ::contributors) } } }
            // GitHub refuses it for very large repositories, those go without
            val code = async { statOf { orNone { api.read("/repos/$repo/stats/code_frequency", refresh) { stat(it, ::code) } } } }
            val hours = async { statOf { orNone { api.read("/repos/$repo/stats/punch_card", refresh) { stat(it, ::hours) } } } }
            // extra, shown only to people who can push
            suspend fun <T> traffic(kind: String, parse: (String) -> T) = try {
                api.read("/repos/$repo/traffic/$kind", refresh, parse = parse)
            } catch (_: java.io.IOException) {
                null
            }
            val views = async { traffic("views", ::traffic) }
            val clones = async { traffic("clones", ::traffic) }
            val sources = async { traffic("popular/referrers", ::visited) }
            val pages = async { traffic("popular/paths", ::visited) }
            val pulse = async { pulse(repo) }
            val data = RepoInsightsData(
                weekly.await().value, views.await()?.value, clones.await()?.value, people.await().value, code.await().value, hours.await().value,
                sources.await()?.value.orEmpty(), pages.await()?.value.orEmpty(), pulse.await()?.value,
            )
            joined(data, listOf(weekly.await(), people.await(), code.await(), hours.await(), views.await(), clones.await()))
        }
    }
}

@Composable
fun SecurityScreen(repo: String, main: MainViewModel) {
    val model: LoadModel<SecurityAlerts> = viewModel(key = "repos:security:$repo") { LoadModel { InsightsSource.security(repo, it) } }
    val web = "${Hosts.web}/$repo/security"
    ScreenScaffold(
        stringResource(R.string.repos_security), main, subtitle = repo,
        actions = { WebMenu(main, web) },
    ) { padding ->
        Loadable(model, Modifier.underBars(padding), onWeb = { main.webLink = web }) { alerts ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = LocalCoveredEnd.current + 24.dp).wrapContentWidth().readable()) {
                AlertGroup(R.string.repos_security_dependabot, alerts.dependencies, main)
                AlertGroup(R.string.repos_security_code, alerts.code, main)
                AlertGroup(R.string.repos_security_secrets, alerts.secrets, main)
                Text(
                    stringResource(R.string.repos_security_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun AlertGroup(title: Int, alerts: List<SecurityAlert>?, main: MainViewModel) {
    Text(
        stringResource(title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 4.dp),
    )
    GroupCard {
        when {
            alerts == null -> Text(stringResource(R.string.repos_security_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            alerts.isEmpty() -> Text(stringResource(R.string.repos_security_none), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            else -> alerts.forEach { a ->
                Row(Modifier.fillMaxWidth().clickable { main.webLink = a.url }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.title, style = MaterialTheme.typography.bodyLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOf(a.detail, timeText(a.createdAt)).filter { it.isNotEmpty() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (a.severity.isNotEmpty()) SeverityChip(a.severity)
                }
            }.also { if (alerts.size >= 100) Hint(R.string.repos_security_more) }
        }
    }
}

/** the scale of github.com: red, orange, yellow, grey */
@Composable
private fun SeverityChip(severity: String) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val (color, label) = when (severity.lowercase()) {
        "critical", "error" -> MaterialTheme.colorScheme.error to stringResource(R.string.repos_severity_critical)
        "high" -> (if (dark) Color(0xFFF0883E) else Color(0xFFBC4C00)) to stringResource(R.string.repos_severity_high)
        "medium", "moderate", "warning" -> (if (dark) Color(0xFFD29922) else Color(0xFF9A6700)) to stringResource(R.string.repos_severity_medium)
        "low", "note" -> MaterialTheme.colorScheme.onSurfaceVariant to stringResource(R.string.repos_severity_low)
        else -> MaterialTheme.colorScheme.onSurfaceVariant to severity.replaceFirstChar { it.uppercase() }
    }
    Box(Modifier.padding(start = 8.dp)) { Badge(label, color) }
}

@Composable
fun InsightsScreen(repo: String, main: MainViewModel) {
    val model: LoadModel<RepoInsightsData> = viewModel(key = "repos:insights:$repo") { LoadModel { InsightsSource.insights(repo, it) } }
    val web = "${Hosts.web}/$repo/pulse"
    ScreenScaffold(
        stringResource(R.string.repos_insights), main, subtitle = repo,
        actions = { WebMenu(main, web) },
    ) { padding ->
        Loadable(model, Modifier.underBars(padding), onWeb = { main.webLink = web }) { data ->
            var looks by rememberSaveable { mutableIntStateOf(0) }
            LaunchedEffect(data) {
                if (!data.counting || looks >= 5) return@LaunchedEffect
                kotlinx.coroutines.delay(3_000L * (looks + 1))
                looks++
                model.revalidate(true)
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = LocalCoveredEnd.current + 24.dp).wrapContentWidth().readable()) {
                data.pulse?.let { PulseCard(it) { page -> main.openLink("${Hosts.web}/$repo/$page") } }
                Heading(R.string.repos_insights_commits)
                GroupCard {
                    StatBody(data.weeklyCommits, looks < 5, R.string.repos_insights_no_commits, { it.sum() == 0 }, { model.load(true) }) { weeks ->
                        Column(Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.repos_insights_commits_year, weeks.sum()), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(12.dp))
                            val sunday = remember(weeks) { LocalDate.now(ZoneOffset.UTC).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)) }
                            BarChart(weeks) { weekText(sunday.minusWeeks(weeks.lastIndex - it.toLong())) }
                        }
                    }
                }
                CodeCard(data.code, looks < 5) { model.load(true) }
                HoursCard(data.hours, looks < 5) { model.load(true) }
                if (data.views != null || data.clones != null) {
                    Heading(R.string.repos_insights_traffic)
                    GroupCard {
                        Column(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp)) {
                            data.views?.let { TrafficPart(stringResource(R.string.repos_insights_views), it) }
                            data.clones?.let { TrafficPart(stringResource(R.string.repos_insights_clones), it) }
                        }
                    }
                }
                VisitedCard(R.string.repos_insights_sources, data.sources) {}
                VisitedCard(R.string.repos_insights_pages, data.pages) { v -> v.path?.let { main.openLink(Hosts.web + it) } }
                Heading(R.string.repos_contributors)
                GroupCard {
                    StatBody(data.contributors, looks < 5, R.string.repos_none_yet, { it.isEmpty() }, { model.load(true) }) { people ->
                        val top = people.first().second.coerceAtLeast(1)
                        people.forEach { (login, commits) ->
                            Row(Modifier.fillMaxWidth().clickable { main.openLink(profileUrl(login)) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Avatar(login, null, 28.dp, profile = true)
                                Row(Modifier.padding(start = 12.dp).weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                    Text(shownLogin(login), Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    BotMark(login)
                                }
                                val primary = MaterialTheme.colorScheme.primary
                                Canvas(Modifier.padding(start = 12.dp).weight(1f).height(8.dp)) {
                                    drawRoundRect(primary, size = Size(size.width * commits / top, size.height), cornerRadius = CornerRadius(size.height / 2))
                                }
                                Text(compactCount(commits), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** counting, refused and empty say different things */
@Composable
internal fun <T> StatBody(stat: Stat<T>, soon: Boolean, none: Int, empty: (T) -> Boolean, onRetry: () -> Unit, content: @Composable (T) -> Unit) {
    when (stat) {
        is Stat.Failed -> ProblemLine(stat.problem, onRetry = onRetry)
        Stat.Counting -> Hint(if (soon) R.string.repos_insights_computing else R.string.repos_insights_later)
        is Stat.Known -> if (empty(stat.value)) Hint(none) else content(stat.value)
    }
}

@Composable
internal fun Hint(text: Int) = Text(stringResource(text), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))

@Composable
internal fun Heading(text: Int) {
    Text(
        stringResource(text), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
internal fun Figure(label: String, total: Int, unique: Int) {
    Column {
        Text(compactCount(total), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(stringResource(R.string.repos_insights_unique, compactCount(unique)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
