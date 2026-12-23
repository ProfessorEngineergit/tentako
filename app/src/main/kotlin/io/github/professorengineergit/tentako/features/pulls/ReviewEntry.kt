package io.github.professorengineergit.tentako.features.pulls

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.features.repos.Avatar
import io.github.professorengineergit.tentako.features.repos.profileTap
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.timeText

/** a submitted review between the comments */
@Composable
fun ReviewEntry(review: ReviewInfo, thread: Thread, main: MainViewModel) {
    val text = when (review.state) {
        ReviewState.APPROVED -> R.string.pulls_entry_approved
        ReviewState.CHANGES_REQUESTED -> R.string.pulls_entry_changes
        ReviewState.DISMISSED -> R.string.pulls_entry_dismissed
        else -> R.string.pulls_entry_reviewed
    }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(reviewIcon(review.state), null, tint = reviewColor(review.state), modifier = Modifier.size(18.dp))
            Row(
                Modifier.padding(start = 8.dp).weight(1f, fill = false).clip(RoundedCornerShape(12.dp)).profileTap(review.author, true).padding(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(review.author, null, 20.dp)
                Text(
                    stringResource(text, review.author), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            review.submittedAt?.let { Text(" · " + timeText(it), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
        }
        if (review.body.isNotBlank()) MarkdownText(review.body)
        if (review.state != ReviewState.APPROVED) {
            TextButton(onClick = {
                main.navigate(Route.Screen(PullsFeature.id, PullsPath.Files(thread.repository, thread.number).parts()))
            }) { Text(stringResource(R.string.pulls_open_files)) }
        }
    }
}
