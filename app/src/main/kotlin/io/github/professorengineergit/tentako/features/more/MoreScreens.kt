package io.github.professorengineergit.tentako.features.more

import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import androidx.compose.foundation.lazy.rememberLazyListState
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.ToTop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.produceState
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.features.actions.ActionsIcons
import io.github.professorengineergit.tentako.features.actions.runColors
import io.github.professorengineergit.tentako.features.people.PeopleFeature
import io.github.professorengineergit.tentako.features.repos.Avatar
import io.github.professorengineergit.tentako.features.repos.LoadModel
import io.github.professorengineergit.tentako.features.repos.Loadable
import io.github.professorengineergit.tentako.features.repos.ReadableWidth
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import io.github.professorengineergit.tentako.features.repos.RepoPaths
import io.github.professorengineergit.tentako.features.repos.repos
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.timeText

/** waiting changes of this package by tag; [onSent] when one of them got through */
@Composable
private fun waiting(onSent: () -> Unit): Map<String, Outbox.Pending> {
    val all by AppGraph.outbox.state.collectAsStateWithLifecycle()
    val mine = all.filter { it.tag?.startsWith(MoreActions.PREFIX) == true }.associateBy { it.tag!! }
    var before by remember { mutableStateOf(mine.keys) }
    LaunchedEffect(mine.keys) {
        if ((before - mine.keys).isNotEmpty()) onSent()
        before = mine.keys
    }
    return mine
}

private fun sent(pending: Outbox.Pending?, @StringRes text: Int, vararg args: String) {
    if (AppGraph.session.demo) Snacks.show(Snack(R.string.repos_demo_not_sent))
    else if (pending != null) Snacks.show(Snack(text, args.toList(), R.string.undo.takeIf { AppGraph.settings.value.undoSeconds > 0 }) { AppGraph.outbox.cancel(pending.id) })
}

@Composable
private fun WebButton(main: MainViewModel, url: String) {
    IconButton(onClick = { main.webLink = url }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }
}

private fun <T> LazyListScope.rows(items: List<T>, key: (T) -> Any, row: @Composable (T) -> Unit) = items(items.size, key = { key(items[it]) }) { i ->
    Box(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().grouped(i, items.size)) { row(items[i]) }
}

@Composable
private fun Rows(content: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = listEnd(), horizontalAlignment = Alignment.CenterHorizontally, content = content)
        ToTop(list, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
    }
}

@Composable
internal fun Line(
    title: String, detail: String?, onClick: (() -> Unit)? = null, leading: @Composable () -> Unit, trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 64.dp)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrEmpty()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing()
    }
}

@Composable
internal fun Mark(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) = Icon(icon, null, Modifier.size(24.dp), tint = tint)

internal fun joined(vararg parts: String?) = parts.filterNot { it.isNullOrEmpty() }.joinToString(" · ")

@Composable
fun InvitationsScreen(main: MainViewModel) {
    val model: LoadModel<List<Invitation>> = viewModel(key = "more:invitations") { LoadModel { MoreSource.invitations(it) } }
    val waiting = waiting { model.load(true) }
    ScreenScaffold(stringResource(R.string.more_invitations), main) { padding ->
        Loadable(model, Modifier.underBars(padding)) { all ->
            // an answer on its way counts as given
            val open = all.filter { i -> waiting[MoreActions.tag(i)].let { it == null || it.error != null } }
            if (open.isEmpty()) return@Loadable EmptyState(TentakoIcons.Done, stringResource(R.string.more_no_invitations), stringResource(R.string.more_no_invitations_text))
            Rows {
                rows(open, { it.key }) { i ->
                    Column(Modifier.padding(bottom = 8.dp)) {
                        Line(
                            i.name,
                            joined(
                                if (i.id == null) stringResource(R.string.more_invited_org) else i.inviter?.let { stringResource(R.string.more_invited_by, it) },
                                i.at?.let { timeText(it) },
                                if (i.expired) stringResource(R.string.more_invitation_expired) else null,
                                waiting[MoreActions.tag(i)]?.error,
                            ),
                            onClick = { main.openLink("${Hosts.web}/${i.name}") }, leading = { Avatar(i.name.substringBefore('/'), i.avatar, 40.dp, square = i.id == null) },
                        )
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                            OutlinedButton(onClick = { sent(MoreActions.answer(i, false), R.string.more_declined, i.name) }) { Text(stringResource(R.string.more_decline)) }
                            if (!i.expired) FilledTonalButton(onClick = { sent(MoreActions.answer(i, true), R.string.more_accepted, i.name) }) { Text(stringResource(R.string.more_accept)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ActivityScreen(repo: String, main: MainViewModel) {
    val model: LoadModel<List<RepoEvent>> = viewModel(key = "more:activity:$repo") { LoadModel { MoreSource.activity(repo, it) } }
    val web = "${Hosts.web}/$repo/activity"
    val waiting = waiting { model.load(true) }
    ScreenScaffold(stringResource(R.string.more_activity), main, subtitle = repo, actions = { WebButton(main, web) }) { padding ->
        Loadable(model, Modifier.underBars(padding), onWeb = { main.webLink = web }) { events ->
            if (events.isEmpty()) return@Loadable EmptyState(RepoIcons.History, stringResource(R.string.more_no_activity))
            val gone = remember(events) { MoreParse.restorable(events) }
            Rows {
                rows(events, { it.id }) { e ->
                    val restoring = waiting[MoreActions.restoreTag(repo, e.branch)]
                    Line(
                        stringResource(eventText(e.type), e.branch), joined(e.actor, timeText(e.at), restoring?.error),
                        onClick = target(repo, e)?.let { url -> { main.openLink(url) } },
                        leading = { Mark(eventIcon(e.type), if (e.type == RepoEvent.Type.FORCE_PUSH) runColors().attention else MaterialTheme.colorScheme.onSurfaceVariant) },
                    ) {
                        if (e.id in gone) TextButton(
                            enabled = restoring == null || restoring.error != null,
                            onClick = { sent(MoreActions.restore(repo, e), R.string.more_restored, e.branch) },
                        ) { Text(stringResource(if (restoring != null && restoring.error == null) R.string.more_restoring else R.string.more_restore)) }
                    }
                }
            }
        }
    }
}

/** the change itself, or the branch, or nothing where there is nothing left to see */
internal fun target(repo: String, e: RepoEvent): String? = when (e.type) {
    RepoEvent.Type.BRANCH_CREATED -> "${Hosts.web}/$repo/tree/${e.branch}"
    RepoEvent.Type.BRANCH_DELETED -> "${Hosts.web}/$repo/commit/${e.before}"
    RepoEvent.Type.OTHER -> null
    else -> "${Hosts.web}/$repo/compare/${e.before}...${e.after}"
}

@StringRes
private fun eventText(type: RepoEvent.Type) = when (type) {
    RepoEvent.Type.PUSH -> R.string.more_event_push
    RepoEvent.Type.FORCE_PUSH -> R.string.more_event_force
    RepoEvent.Type.BRANCH_CREATED -> R.string.more_event_created
    RepoEvent.Type.BRANCH_DELETED -> R.string.more_event_deleted
    RepoEvent.Type.PR_MERGED -> R.string.more_event_merged
    RepoEvent.Type.QUEUE_MERGED -> R.string.more_event_queue
    RepoEvent.Type.OTHER -> R.string.more_event_other
}

private fun eventIcon(type: RepoEvent.Type) = when (type) {
    RepoEvent.Type.PUSH, RepoEvent.Type.FORCE_PUSH -> TentakoIcons.Commit
    RepoEvent.Type.PR_MERGED, RepoEvent.Type.QUEUE_MERGED -> TentakoIcons.Merged
    RepoEvent.Type.BRANCH_CREATED, RepoEvent.Type.BRANCH_DELETED -> RepoIcons.Branch
    RepoEvent.Type.OTHER -> RepoIcons.History
}

@Composable
fun DeploymentsScreen(repo: String, main: MainViewModel) {
    val model: LoadModel<List<Deployment>> = viewModel(key = "more:deployments:$repo") { LoadModel { MoreSource.deployments(repo) } }
    val web = "${Hosts.web}/$repo/deployments"
    ScreenScaffold(stringResource(R.string.more_deployments), main, subtitle = repo, actions = { WebButton(main, web) }) { padding ->
        Loadable(model, Modifier.underBars(padding), onWeb = { main.webLink = web }) { all ->
            if (all.isEmpty()) return@Loadable EmptyState(TentakoIcons.Checks, stringResource(R.string.more_no_deployments))
            Rows {
                // newest environment first, newest deployment first inside
                all.sortedByDescending { it.at }.groupBy { it.environment }.forEach { (environment, list) ->
                    item(key = "env:$environment") { SectionHeader(environment.ifEmpty { stringResource(R.string.more_no_environment) }, Modifier.widthIn(max = ReadableWidth)) }
                    rows(list, { it.id }) { d ->
                        val (text, color, icon) = deployState(d.state)
                        Line(
                            d.title?.let(Emoji::replace) ?: d.sha.take(7), joined(stringResource(text), d.ref ?: d.sha.take(7), timeText(d.at)),
                            onClick = { main.openLink("${Hosts.web}/$repo/commit/${d.sha}") },
                            leading = { Mark(icon, color) },
                        ) {
                            d.logUrl?.let { url -> IconButton(onClick = { main.openLink(url) }) { Icon(RepoIcons.Raw, stringResource(R.string.more_deploy_log)) } }
                            d.siteUrl?.let { url -> IconButton(onClick = { main.webLink = url }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.more_deploy_site)) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun deployState(state: Deployment.State): Triple<Int, Color, ImageVector> {
    val colors = runColors()
    return when (state) {
        Deployment.State.ACTIVE -> Triple(R.string.more_deploy_active, colors.success, ActionsIcons.Success)
        Deployment.State.WAITING -> Triple(R.string.more_deploy_waiting, colors.attention, ActionsIcons.Waiting)
        Deployment.State.RUNNING -> Triple(R.string.more_deploy_running, colors.attention, ActionsIcons.Queued)
        Deployment.State.FAILED -> Triple(R.string.more_deploy_failed, colors.failure, ActionsIcons.Failure)
        Deployment.State.INACTIVE -> Triple(R.string.more_deploy_inactive, colors.neutral, ActionsIcons.Skipped)
        Deployment.State.UNKNOWN -> Triple(R.string.more_deploy_unknown, colors.neutral, ActionsIcons.Skipped)
    }
}

@Composable
fun TeamsScreen(org: String, main: MainViewModel) {
    val model: LoadModel<List<Team>> = viewModel(key = "more:teams:$org") { LoadModel { MoreSource.teams(org, it) } }
    val web = "${Hosts.web}/orgs/$org/teams"
    ScreenScaffold(stringResource(R.string.more_teams), main, subtitle = org, actions = { WebButton(main, web) }) { padding ->
        Loadable(model, Modifier.underBars(padding), onWeb = { main.webLink = web }) { teams ->
            if (teams.isEmpty()) return@Loadable EmptyState(RepoIcons.People, stringResource(R.string.more_no_teams), stringResource(R.string.more_no_teams_text))
            Rows {
                rows(teams, { it.slug }) { t ->
                    Line(
                        t.name, joined(t.parent?.let { stringResource(R.string.more_team_in, it) }, t.description), onClick = { main.navigate(MoreFeature.screen("teams", org, t.slug)) },
                        leading = { Mark(if (t.secret) RepoIcons.Lock else RepoIcons.People) },
                    )
                }
            }
        }
    }
}

@Composable
fun TeamScreen(org: String, slug: String, main: MainViewModel) {
    val model: LoadModel<TeamDetail> = viewModel(key = "more:team:$org/$slug") { LoadModel { MoreSource.team(org, slug, it) } }
    val state by model.state.collectAsStateWithLifecycle()
    val web = "${Hosts.web}/orgs/$org/teams/$slug"
    ScreenScaffold(state.loaded?.value?.team?.name ?: slug, main, subtitle = org, actions = { WebButton(main, web) }) { padding ->
        Loadable(model, Modifier.underBars(padding), onWeb = { main.webLink = web }) { d ->
            Rows {
                d.team.description?.let { text ->
                    item { Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.widthIn(max = ReadableWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) }
                }
                item { SectionHeader(pluralStringResource(R.plurals.more_members, d.members.size, d.members.size), Modifier.widthIn(max = ReadableWidth)) }
                rows(d.members, { "m:${it.login}" }) { m -> Line(m.login, null, { main.navigate(PeopleFeature.screen("user", m.login)) }, { Avatar(m.login, m.avatar, 36.dp) }) }
                item { SectionHeader(pluralStringResource(R.plurals.more_repositories, d.repositories.size, d.repositories.size), Modifier.widthIn(max = ReadableWidth)) }
                rows(d.repositories, { "r:$it" }) { r -> Line(r, null, { main.repos(RepoPaths.repo(r)) }, { Mark(RepoIcons.Repo) }) }
            }
        }
    }
}

/** on the menu of a profile. Unblocking happens at once, blocking asks first: [ask] true */
@Composable
fun BlockMenuItem(login: String, close: (ask: Boolean) -> Unit) {
    val blocked by produceState(false, login) { value = runCatching { MoreSource.blocked(false).value.any { it.login.equals(login, ignoreCase = true) } }.getOrDefault(false) }
    DropdownMenuItem(text = { Text(stringResource(if (blocked) R.string.more_unblock else R.string.more_block)) }, onClick = {
        close(!blocked)
        if (blocked) sent(MoreActions.block(login, false), R.string.more_unblocked, login)
    })
}

@Composable
fun BlockDialog(login: String, close: () -> Unit) = AlertDialog(
    onDismissRequest = close,
    title = { Text(stringResource(R.string.more_block_title, login)) },
    text = { Text(stringResource(R.string.more_block_text)) },
    confirmButton = {
        TextButton(onClick = { close(); sent(MoreActions.block(login, true), R.string.more_blocked_now, login) }) { Text(stringResource(R.string.more_block), color = MaterialTheme.colorScheme.error) }
    },
    dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } },
)

@Composable
fun BlockedScreen(main: MainViewModel) {
    val model: LoadModel<List<TeamMember>> = viewModel(key = "more:blocked") { LoadModel { MoreSource.blocked(it) } }
    val waiting = waiting { model.load(true) }
    val web = "${Hosts.web}/settings/blocked_users"
    ScreenScaffold(stringResource(R.string.more_blocked), main, actions = { WebButton(main, web) }) { padding ->
        Loadable(model, Modifier.underBars(padding), onWeb = { main.webLink = web }) { all ->
            val people = all.filter { p -> waiting[MoreActions.blockTag(p.login)].let { it == null || it.error != null } }
            if (people.isEmpty()) return@Loadable EmptyState(TentakoIcons.Done, stringResource(R.string.more_no_blocked), stringResource(R.string.more_no_blocked_text))
            Rows {
                rows(people, { it.login }) { p ->
                    Line(p.login, waiting[MoreActions.blockTag(p.login)]?.error, { main.navigate(PeopleFeature.screen("user", p.login)) }, { Avatar(p.login, p.avatar, 36.dp) }) {
                        TextButton(onClick = { sent(MoreActions.block(p.login, false), R.string.more_unblocked, p.login) }) { Text(stringResource(R.string.more_unblock)) }
                    }
                }
            }
        }
    }
}

@Composable
fun StatusScreen(main: MainViewModel) {
    val model: LoadModel<ServiceStatus> = viewModel(key = "more:status") { LoadModel { MoreSource.status() } }
    ScreenScaffold(stringResource(R.string.more_status), main, actions = { WebButton(main, MoreParse.STATUS_PAGE) }) { padding ->
        Loadable(model, Modifier.underBars(padding), onWeb = { main.webLink = MoreParse.STATUS_PAGE }) { s ->
            Rows {
                item {
                    val (text, color) = level(s.worst)
                    Row(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(levelIcon(s.worst), null, Modifier.size(36.dp), tint = color)
                        Text(
                            stringResource(if (s.worst == ServiceStatus.Level.OK) R.string.more_status_all_ok else text),
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 16.dp),
                        )
                    }
                }
                rows(s.incidents, { "i:${it.url}:${it.name}" }) { i -> Line(i.name, joined(timeText(i.at), i.update), { main.webLink = i.url }, { Mark(levelIcon(i.impact), level(i.impact).second) }) }
                item { SectionHeader(stringResource(R.string.more_status_parts), Modifier.widthIn(max = ReadableWidth)) }
                rows(s.parts, { "p:${it.name}" }) { p ->
                    val (text, color) = level(p.level)
                    Line(p.name, stringResource(text), null, { Mark(levelIcon(p.level), color) })
                }
            }
        }
    }
}

private fun levelIcon(level: ServiceStatus.Level) = when (level) {
    ServiceStatus.Level.OK -> ActionsIcons.Success
    ServiceStatus.Level.MAINTENANCE, ServiceStatus.Level.DEGRADED -> ActionsIcons.Waiting
    ServiceStatus.Level.PARTIAL, ServiceStatus.Level.MAJOR -> ActionsIcons.Failure
}

@Composable
private fun level(level: ServiceStatus.Level): Pair<Int, Color> {
    val colors = runColors()
    return when (level) {
        ServiceStatus.Level.OK -> R.string.more_status_ok to colors.success
        ServiceStatus.Level.MAINTENANCE -> R.string.more_status_maintenance to colors.attention
        ServiceStatus.Level.DEGRADED -> R.string.more_status_degraded to colors.attention
        ServiceStatus.Level.PARTIAL -> R.string.more_status_partial to colors.failure
        ServiceStatus.Level.MAJOR -> R.string.more_status_major to colors.failure
    }
}
