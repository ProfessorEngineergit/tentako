package io.github.professorengineergit.tentako.features.repos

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.timeText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One open security alert: a vulnerable dependency, a code scanning finding or a leaked secret. */
data class SecurityAlert(val kind: Kind, val title: String, val detail: String, val severity: String, val url: String, val createdAt: Long) {
    enum class Kind { DEPENDENCY, CODE, SECRET }
}

/** Each list is null when GitHub refused it: not enabled, or no access with this token. */
data class SecurityAlerts(val dependencies: List<SecurityAlert>?, val code: List<SecurityAlert>?, val secrets: List<SecurityAlert>?)

/** Weekly commits for the last year, the last two weeks' traffic (null without push access) and the top contributors. */
data class RepoInsightsData(
    val weeklyCommits: List<Int>?,
    val views: Pair<Int, Int>?, val clones: Pair<Int, Int>?, val dailyViews: List<Int>,
    val contributors: List<Pair<String, Int>>,
)

object InsightsSource {
    private val json = Json { ignoreUnknownKeys = true }
    private fun JsonElement?.obj() = this as? JsonObject
    private fun JsonElement?.arr() = this as? JsonArray
    private fun JsonElement?.str() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonElement?.int() = (this as? JsonPrimitive)?.content?.toIntOrNull()
    private fun date(s: String?) = s?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L

    /** Null when GitHub refuses (403/404): the feature is off or this token may not see it. */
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
                listOf(SecurityAlert(SecurityAlert.Kind.DEPENDENCY, "Regular expression denial of service in markdown-it", "markdown-it · npm", "medium", "https://github.com", now - 86_400_000L * 3)),
                emptyList(), null,
            ), now, null)
        }
        val api = AppGraph.api
        return coroutineScope {
            val deps = async { orNull { api.read("/repos/$repo/dependabot/alerts?state=open&per_page=100", refresh, parse = ::dependabot).value } }
            val code = async { orNull { api.read("/repos/$repo/code-scanning/alerts?state=open&per_page=100", refresh, parse = ::codeScanning).value } }
            val secrets = async { orNull { api.read("/repos/$repo/secret-scanning/alerts?state=open&per_page=100", refresh, parse = ::secrets).value } }
            Loaded(SecurityAlerts(deps.await(), code.await(), secrets.await()), now, null)
        }
    }

    fun weekly(body: String): List<Int>? = runCatching { json.parseToJsonElement(body).arr()?.mapNotNull { it.obj()?.get("total").int() } }.getOrNull()?.takeIf { it.isNotEmpty() }

    fun traffic(body: String): Triple<Int, Int, List<Int>> {
        val o = json.parseToJsonElement(body).obj()
        val days = (o?.get("views") ?: o?.get("clones")).arr().orEmpty().mapNotNull { it.obj()?.get("count").int() }
        return Triple(o?.get("count").int() ?: 0, o?.get("uniques").int() ?: 0, days)
    }

    fun contributors(body: String): List<Pair<String, Int>> = runCatching {
        json.parseToJsonElement(body).arr().orEmpty().mapNotNull { c ->
            val o = c.obj() ?: return@mapNotNull null
            (o["author"].obj()?.get("login").str() ?: return@mapNotNull null) to (o["total"].int() ?: 0)
        }.sortedByDescending { it.second }.take(10)
    }.getOrDefault(emptyList())

    suspend fun insights(repo: String, refresh: Boolean): Loaded<RepoInsightsData> {
        val now = System.currentTimeMillis()
        if (AppGraph.session.demo) {
            val weeks = List(52) { i -> ((kotlin.math.sin(i / 5.0) + 1.3) * 9).toInt() + (i % 7) }
            return Loaded(RepoInsightsData(weeks, 1840 to 412, 96 to 31, List(14) { 90 + (it * 37 % 80) }, listOf("coral" to 412, "drift" to 188, "tide" to 61)), now, null)
        }
        val api = AppGraph.api
        return coroutineScope {
            // Statistics are computed on demand: GitHub answers 202 with no data the first time.
            val weekly = async { runCatching { api.read("/repos/$repo/stats/commit_activity", refresh, parse = ::weekly).value }.getOrNull() }
            val people = async { runCatching { api.read("/repos/$repo/stats/contributors", refresh, parse = ::contributors).value }.getOrDefault(emptyList()) }
            val views = async { orNull { api.read("/repos/$repo/traffic/views", refresh, parse = ::traffic).value } }
            val clones = async { orNull { api.read("/repos/$repo/traffic/clones", refresh, parse = ::traffic).value } }
            val v = runCatching { views.await() }.getOrNull()
            val c = runCatching { clones.await() }.getOrNull()
            Loaded(RepoInsightsData(weekly.await(), v?.let { it.first to it.second }, c?.let { it.first to it.second }, v?.third.orEmpty(), people.await()), now, null)
        }
    }
}

@Composable
fun SecurityScreen(repo: String, main: MainViewModel) {
    val model: LoadModel<SecurityAlerts> = viewModel(key = "repos:security:$repo") { LoadModel { InsightsSource.security(repo, it) } }
    val web = "https://github.com/$repo/security"
    ScreenScaffold(
        stringResource(R.string.repos_security), main, subtitle = repo,
        actions = { IconButton(onClick = { main.webLink = web }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) } },
    ) { padding ->
        Loadable(model, Modifier.padding(padding), onWeb = { main.webLink = web }) { alerts ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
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
                        Text(a.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOf(a.detail, timeText(a.createdAt)).filter { it.isNotEmpty() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (a.severity.isNotEmpty()) SeverityChip(a.severity)
                }
            }
        }
    }
}

@Composable
private fun SeverityChip(severity: String) {
    val colors = MaterialTheme.colorScheme
    val (bg, fg) = when (severity.lowercase()) {
        "critical", "high", "error" -> colors.errorContainer to colors.onErrorContainer
        "medium", "moderate", "warning" -> colors.tertiaryContainer to colors.onTertiaryContainer
        else -> colors.surfaceContainerHighest to colors.onSurfaceVariant
    }
    Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(50)) {
        Text(severity.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

@Composable
fun InsightsScreen(repo: String, main: MainViewModel) {
    val model: LoadModel<RepoInsightsData> = viewModel(key = "repos:insights:$repo") { LoadModel { InsightsSource.insights(repo, it) } }
    val web = "https://github.com/$repo/pulse"
    ScreenScaffold(
        stringResource(R.string.repos_insights), main, subtitle = repo,
        actions = { IconButton(onClick = { main.webLink = web }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) } },
    ) { padding ->
        Loadable(model, Modifier.padding(padding), onWeb = { main.webLink = web }) { data ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                Heading(R.string.repos_insights_commits)
                GroupCard {
                    val weeks = data.weeklyCommits
                    if (weeks == null) Text(stringResource(R.string.repos_insights_computing), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                    else Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.repos_insights_commits_year, weeks.sum()), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(12.dp))
                        Bars(weeks, MaterialTheme.colorScheme.primary)
                    }
                }
                if (data.views != null || data.clones != null) {
                    Heading(R.string.repos_insights_traffic)
                    GroupCard {
                        Column(Modifier.padding(16.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                data.views?.let { Figure(stringResource(R.string.repos_insights_views), it.first, it.second) }
                                data.clones?.let { Figure(stringResource(R.string.repos_insights_clones), it.first, it.second) }
                            }
                            if (data.dailyViews.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                Bars(data.dailyViews, MaterialTheme.colorScheme.tertiary)
                            }
                        }
                    }
                }
                if (data.contributors.isNotEmpty()) {
                    Heading(R.string.repos_contributors)
                    GroupCard {
                        val top = data.contributors.first().second.coerceAtLeast(1)
                        data.contributors.forEach { (login, commits) ->
                            Row(Modifier.fillMaxWidth().clickable { main.openLink("https://github.com/$login") }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Avatar(login, "https://avatars.githubusercontent.com/$login?s=64", 28.dp)
                                Text(login, Modifier.padding(start = 12.dp).width(110.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val primary = MaterialTheme.colorScheme.primary
                                Canvas(Modifier.weight(1f).height(8.dp)) {
                                    drawRoundRect(primary, size = Size(size.width * commits / top, size.height), cornerRadius = CornerRadius(size.height / 2))
                                }
                                Text(commits.toString(), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: Int) {
    Text(
        stringResource(text), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun Figure(label: String, total: Int, unique: Int) {
    Column {
        Text(compactCount(total), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(stringResource(R.string.repos_insights_unique, compactCount(unique)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Bars(values: List<Int>, color: Color) {
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(Modifier.fillMaxWidth().height(72.dp)) {
        val slot = size.width / values.size
        val bar = (slot * 0.7f).coerceAtLeast(1f)
        values.forEachIndexed { i, v ->
            val h = (size.height * v / max).coerceAtLeast(2f)
            drawRoundRect(if (v == 0) track else color, Offset(i * slot, size.height - h), Size(bar, h), CornerRadius(bar / 2))
        }
    }
}
