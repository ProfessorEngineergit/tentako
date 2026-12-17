package io.github.professorengineergit.tentako.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.lazy.items
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.ItemState
import java.text.NumberFormat


/** Pull requests that wait for the user's review: how many, and which. */
class ReviewsWidget : TentakoWidget(WidgetKind.REVIEWS) {
    override val sizeMode = SizeMode.Exact
    override val previewSizeMode = SizeMode.Responsive(setOf(DpSize(180.dp, 180.dp)))

    @Composable
    override fun Content(state: WidgetState) =
        SearchListContent(state, WidgetApi.key(SearchType.ISSUES, WidgetApi.REVIEWS_QUERY), R.drawable.widget_ic_review,
            LocalContext.current.getString(R.string.widget_reviews_title), WidgetLinks.pulls(PullsScope.REVIEW_REQUESTED))
}

class ReviewsWidgetReceiver : TentakoWidgetReceiver() {
    override val glanceAppWidget = ReviewsWidget()
}

/** The user's own pull requests, review requests or assigned ones, as chosen. */
class PullsWidget : TentakoWidget(WidgetKind.PULLS) {
    override val sizeMode = SizeMode.Exact
    override val previewSizeMode = SizeMode.Responsive(setOf(DpSize(250.dp, 200.dp)))

    @Composable
    override fun Content(state: WidgetState) {
        val scope = state.config.pulls
        SearchListContent(
            state, WidgetApi.key(SearchType.ISSUES, WidgetApi.pullsQuery(scope)), R.drawable.widget_ic_pull,
            LocalContext.current.getString(pullsTitle(scope)), WidgetLinks.pulls(scope),
        )
    }
}

class PullsWidgetReceiver : TentakoWidgetReceiver() {
    override val glanceAppWidget = PullsWidget()
}

/** A saved search of issues, pull requests or repositories. */
class SearchWidget : TentakoWidget(WidgetKind.SEARCH) {
    override val sizeMode = SizeMode.Exact
    override val previewSizeMode = SizeMode.Responsive(setOf(DpSize(250.dp, 200.dp)))

    @Composable
    override fun Content(state: WidgetState) {
        val config = state.config
        SearchListContent(
            state, WidgetApi.key(config.searchType, config.query),
            if (config.searchType == SearchType.REPOSITORIES) R.drawable.widget_ic_repo else R.drawable.widget_ic_search,
            config.query.ifBlank { LocalContext.current.getString(R.string.widget_search_name) },
            WidgetLinks.search(config.searchType, config.query),
        )
    }
}

class SearchWidgetReceiver : TentakoWidgetReceiver() {
    override val glanceAppWidget = SearchWidget()
}

internal fun pullsTitle(scope: PullsScope): Int = when (scope) {
    PullsScope.REVIEW_REQUESTED -> R.string.widget_reviews_title
    PullsScope.CREATED -> R.string.widget_pulls_created
    PullsScope.ASSIGNED -> R.string.widget_pulls_assigned
}

/** Header with the total, then one row per result. Shared by every search-based widget. */
@Composable
internal fun SearchListContent(state: WidgetState, key: String, icon: Int, defaultTitle: String, natural: WidgetTarget) {
    val context = LocalContext.current
    val config = state.config
    val headerTap = tapAction(context, config.headerTap, natural, state.appWidgetId, state.interactive)
    val bodyTap = tapAction(context, config.bodyTap, natural, state.appWidgetId, state.interactive)
    val blankSearch = WidgetApi.queryOf(key).isBlank()
    val entry = if (blankSearch) null else state.list(key)
    WidgetSurface(bodyTap, padding = 12) {
        if (state.signedOut) {
            SignedOut()
            return@WidgetSurface
        }
        if (blankSearch) {
            Message(
                context.getString(R.string.widget_search_setup), context.getString(R.string.widget_search_setup_text), icon,
                GlanceModifier.defaultWeight(),
            )
            return@WidgetSurface
        }
        val size = LocalSize.current
        val count = entry?.takeIf { it.problem == null }?.let { NumberFormat.getIntegerInstance().format(it.total) }
        val title = config.style.title.ifEmpty { defaultTitle }
        when (WidgetLayout.listLayout(size.width.value, size.height.value)) {
            ListLayout.BADGE -> BadgeContent(icon, count, null, headerTap)
            ListLayout.COUNT -> BadgeContent(icon, count, title, headerTap)
            ListLayout.STRIP -> {
                Header(icon, title, count, headerTap) { if (config.showRefresh) RefreshButton(state.interactive, state.busy) }
                UpdatedLine(entry?.fetchedAt, entry?.stale == true, GlanceModifier.padding(start = 4.dp, top = 4.dp))
            }
            ListLayout.LIST -> {
                if (config.style.showHeader) {
                    Header(icon, title, count, headerTap) { if (config.showRefresh) RefreshButton(state.interactive, state.busy) }
                    Spacer(GlanceModifier.height(8.dp))
                }
                val problem = problemText(context, entry?.problem)
                when {
                    entry == null -> Message(context.getString(R.string.widget_loading), null, null, GlanceModifier.defaultWeight())
                    problem != null -> Message(problem, null, null, GlanceModifier.defaultWeight())
                    entry.items.isEmpty() -> Message(context.getString(R.string.widget_list_empty), null, R.drawable.widget_ic_done, GlanceModifier.defaultWeight())
                    else -> {
                        val shown = if (config.rows > 0) entry.items.take(config.rows) else entry.items
                        RowList(shown, state.interactive, config.fields, { it.url.hashCode().toLong() }, GlanceModifier.defaultWeight().fillMaxWidth()) { row ->
                            ResultRow(row, config, state.interactive)
                        }
                    }
                }
                UpdatedLine(entry?.fetchedAt, entry?.stale == true, GlanceModifier.padding(start = 4.dp, top = 6.dp))
            }
        }
    }
}

@Composable
private fun ResultRow(row: ListRow, config: WidgetConfig, interactive: Boolean) {
    val context = LocalContext.current
    val fields = config.fields
    val onClick = if (interactive) openApp(context, row.url) else null
    if (row.kind == RowKind.REPO) {
        val details = listOfNotNull(
            row.description?.takeIf { it.isNotBlank() },
            row.language,
            if (row.stars > 0) "★ ${NumberFormat.getIntegerInstance().format(row.stars)}" else null,
            if (Field.TIME in fields && row.updatedAt > 0) ageText(context, row.updatedAt) else null,
        ).joinToString(" · ").ifEmpty { null }
        ItemRow(R.drawable.widget_ic_repo, androidx.glance.GlanceTheme.colors.onSurfaceVariant, row.title, details, onClick = onClick)
        return
    }
    val pull = row.kind == RowKind.PULL
    val meta = WidgetLayout.metaLine(fields, row.repository, row.number, row.author, row.updatedAt, stateText(context, row.state, pull)) {
        ageText(context, it)
    }
    ItemRow(
        icon = if (pull) R.drawable.widget_ic_pull else R.drawable.widget_ic_issue,
        tint = WidgetColors.state(row.state, pull),
        title = row.title,
        meta = meta,
        labels = if (Field.LABELS in fields) row.labels else emptyList(),
        onClick = onClick,
    )
}

/** Only states worth a word; open is the normal case and needs none. */
private fun stateText(context: Context, state: ItemState?, pull: Boolean): String? = when (state) {
    ItemState.DRAFT -> context.getString(R.string.widget_state_draft)
    ItemState.MERGED -> context.getString(R.string.widget_state_merged)
    ItemState.CLOSED -> context.getString(if (pull) R.string.widget_state_closed else R.string.widget_state_done)
    ItemState.NOT_PLANNED -> context.getString(R.string.widget_state_not_planned)
    else -> null
}

internal fun problemText(context: Context, problem: LoadProblem?): String? = when (problem) {
    null -> null
    LoadProblem.INVALID -> context.getString(R.string.widget_problem_invalid)
    LoadProblem.NOT_FOUND -> context.getString(R.string.widget_problem_not_found)
    LoadProblem.SIGN_IN -> context.getString(R.string.widget_sign_in)
    LoadProblem.UNAVAILABLE -> context.getString(R.string.widget_waiting)
}
