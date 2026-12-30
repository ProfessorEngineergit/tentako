package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.ui.threadTitle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.problem
import io.github.professorengineergit.tentako.ui.stateIcon
import io.github.professorengineergit.tentako.ui.stateText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Issues with these words in their title, to pick one without knowing its number. Not [self], and nothing for a [text] that names one already */
@Composable
internal fun IssueMatches(repository: String, self: Int, text: String, onPick: (Reference) -> Unit) {
    val words = text.trim()
    if (words.length < 2 || IssueReference.parse(words, repository) != null) return
    var found by remember { mutableStateOf<List<Reference>?>(null) }
    var problem by remember { mutableStateOf<Problem?>(null) }
    val context = LocalContext.current
    LaunchedEffect(repository, words) {
        // what was found before stays while typing on, so nothing jumps
        problem = null
        delay(400)
        try {
            found = IssuesStore.references(repository, words, issuesOnly = true).filter { it.number != self }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = e.problem(context)
        }
    }
    val list = found
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    when {
        problem != null -> Text(problem!!.message(), color = MaterialTheme.colorScheme.error)
        list == null -> Text(stringResource(R.string.issues_looking), color = quiet)
        list.isEmpty() -> Text(stringResource(R.string.issues_relation_not_found), color = quiet)
        else -> Column(Modifier.fillMaxWidth()) {
            list.forEach { issue ->
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(issue) }.heightIn(min = 48.dp).padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(stateIcon(issue.state, false), stringResource(stateText(issue.state)), Modifier.size(18.dp), tint = LocalStateColors.current.of(issue.state, false))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(threadTitle(issue.title), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("#${issue.number}", style = MaterialTheme.typography.labelMedium, color = quiet)
                    }
                }
            }
        }
    }
}
