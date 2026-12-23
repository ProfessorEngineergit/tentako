package io.github.professorengineergit.tentako.features.issues

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R

/** filled when the viewer gave it */
@Composable
fun ReactionChip(reaction: Reaction, count: Int, mine: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = pluralStringResource(R.plurals.issues_reaction_count, count, reactionName(reaction), count)
    Surface(
        onClick = onToggle,
        enabled = enabled,
        shape = CircleShape,
        color = if (mine) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (mine) colors.onPrimaryContainer else colors.onSurface,
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = label },
    ) {
        // the emoji jumps when you give it, the number rolls up or down
        val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
        val pop = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(1f) }
        var first by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
        androidx.compose.runtime.LaunchedEffect(mine) {
            if (first) { first = false; return@LaunchedEffect }
            haptics.performHapticFeedback(if (mine) androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm else androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
            if (mine) {
                pop.snapTo(0.6f)
                pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.3f, stiffness = 600f))
            } else {
                pop.animateTo(0.85f, androidx.compose.animation.core.tween(80)); pop.animateTo(1f, androidx.compose.animation.core.spring())
            }
        }
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(reaction.emoji, Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; rotationZ = (1f - pop.value) * -40f })
            if (count > 0) androidx.compose.animation.AnimatedContent(
                count,
                transitionSpec = {
                    val up = targetState > initialState
                    (androidx.compose.animation.slideInVertically { if (up) it else -it } + androidx.compose.animation.fadeIn()) togetherWith
                        (androidx.compose.animation.slideOutVertically { if (up) -it else it } + androidx.compose.animation.fadeOut())
                },
                label = "count",
            ) { n -> Text(" $n", style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
fun reactionName(reaction: Reaction): String = stringResource(
    when (reaction) {
        Reaction.THUMBS_UP -> R.string.issues_reaction_thumbs_up
        Reaction.THUMBS_DOWN -> R.string.issues_reaction_thumbs_down
        Reaction.LAUGH -> R.string.issues_reaction_laugh
        Reaction.HOORAY -> R.string.issues_reaction_hooray
        Reaction.CONFUSED -> R.string.issues_reaction_confused
        Reaction.HEART -> R.string.issues_reaction_heart
        Reaction.ROCKET -> R.string.issues_reaction_rocket
        Reaction.EYES -> R.string.issues_reaction_eyes
    },
)

/** [showAll]: every reaction as a chip; otherwise given ones + a picker button */
@Composable
fun ReactionBar(reactions: Reactions, enabled: Boolean, showAll: Boolean = false, onToggle: (Reaction, Boolean) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Reaction.entries.forEach { r ->
            val count = reactions.counts[r] ?: 0
            if (showAll || count > 0) ReactionChip(r, count, r in reactions.mine, enabled) { onToggle(r, r !in reactions.mine) }
        }
        if (!showAll && enabled) {
            Box {
                IconButton(onClick = { picking = true }) {
                    Icon(IssueIcons.AddReaction, stringResource(R.string.issues_add_reaction), Modifier.size(20.dp))
                }
                DropdownMenu(expanded = picking, onDismissRequest = { picking = false }) {
                    // two rows of four, big enough for a thumb and narrow enough for small phones
                    FlowRow(Modifier.padding(horizontal = 8.dp), maxItemsInEachRow = 4) {
                        Reaction.entries.forEach { r ->
                            val mine = r in reactions.mine
                            val name = reactionName(r)
                            Surface(
                                onClick = { picking = false; onToggle(r, !mine) },
                                shape = CircleShape,
                                color = if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = name }.size(48.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(r.emoji, style = MaterialTheme.typography.titleLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
