package io.github.professorengineergit.tentako.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import io.github.professorengineergit.tentako.R

enum class WorkTab(@get:StringRes override val label: Int, override val query: String) : SearchTab {
    ALL(R.string.filter_all, "is:open archived:false involves:@me"),
    REVIEWS(R.string.work_reviews, "is:open is:pr archived:false review-requested:@me"),
    MINE(R.string.work_mine, "is:open is:pr archived:false author:@me"),
    /** closed ones too, to follow up on them */
    ISSUES(R.string.work_issues, "is:issue archived:false author:@me"),
    ASSIGNED(R.string.work_assigned, "is:open archived:false assignee:@me"),
    MENTIONED(R.string.work_mentioned, "is:open archived:false mentions:@me"),
}

class WorkViewModel : SearchHubViewModel<WorkTab>(WorkTab.entries)

@Composable
fun WorkScreen(model: WorkViewModel, main: MainViewModel) = SearchHubScreen(R.string.tab_work, TentakoIcons.Done, R.string.work_empty, WorkTab.entries, model, main)
