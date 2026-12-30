package io.github.professorengineergit.tentako.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.features.issues.IssuesFeature

enum class ReportTab(@get:StringRes override val label: Int, override val query: String) : SearchTab {
    MINE(R.string.report_mine, WorkTab.ISSUES.query),
    MENTIONED(WorkTab.MENTIONED.label, WorkTab.MENTIONED.query),
}

class ReportsViewModel : SearchHubViewModel<ReportTab>(ReportTab.entries)

/** My work in the simple view: what somebody reported, and a way to report something */
@Composable
fun ReportsScreen(model: ReportsViewModel, main: MainViewModel) {
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    val report = { main.navigate(IssuesFeature.screen("report")) }
    val add = @Composable { IconButton(onClick = report) { Icon(Icons.Filled.Add, stringResource(R.string.report_title)) } }
    if (session == Session.Kind.GUEST) ScreenScaffold(stringResource(R.string.tab_reports), main, actions = { add() }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            EmptyState(TentakoIcons.Report, stringResource(R.string.report_guest), stringResource(R.string.report_guest_text), stringResource(R.string.report_title), report)
        }
    }
    else SearchHubScreen(R.string.tab_reports, TentakoIcons.Report, R.string.report_none, ReportTab.entries, model, main, actions = { add() })
}
