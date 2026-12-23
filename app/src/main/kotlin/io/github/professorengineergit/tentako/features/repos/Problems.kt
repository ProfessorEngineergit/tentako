package io.github.professorengineergit.tentako.features.repos

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.BuildConfig
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.TentakoIcons

/** an organization keeps apps out until someone lets them in. [name] when GitHub says which one */
data class OrgBlock(val name: String?, val grant: String) {
    companion object {
        private val named = Regex("`([A-Za-z0-9-]+)` organization")

        fun of(message: String?, clientId: String = BuildConfig.GITHUB_CLIENT_ID): OrgBlock? {
            message ?: return null
            val app = message.contains("OAuth App access restrictions", ignoreCase = true)
            val sso = message.contains("SAML enforcement", ignoreCase = true)
            if (!app && !sso) return null
            val page = when {
                message.contains("Personal Access Token", ignoreCase = true) -> "settings/tokens"
                clientId.isBlank() || Hosts.enterprise -> "settings/applications"
                else -> "settings/connections/applications/$clientId"
            }
            return OrgBlock(named.find(message)?.groupValues?.get(1), "${Hosts.web}/$page")
        }
    }
}

/** GitHub's long english refusals in one short sentence */
fun Problem.short(): Problem {
    val block = OrgBlock.of(arg) ?: return this
    return if (block.name == null) Problem(R.string.repos_org_blocks) else Problem(R.string.repos_org_blocks_named, block.name)
}

private fun Problem.icon(): ImageVector = when (text) {
    R.string.problem_offline, R.string.problem_network -> TentakoIcons.CloudOff
    R.string.problem_forbidden, R.string.problem_unauthorized, R.string.problem_scopes -> RepoIcons.Lock
    R.string.problem_not_found -> RepoIcons.Question
    else -> if (OrgBlock.of(arg) != null) RepoIcons.Lock else RepoIcons.Alert
}

/** what went wrong and the way out. refusals can only be settled on the website */
@Composable
fun ProblemState(problem: Problem, onWeb: (() -> Unit)? = null, onRetry: () -> Unit) {
    val links = LocalUriHandler.current
    val block = OrgBlock.of(problem.arg)
    val refused = problem.text == R.string.problem_forbidden || problem.text == R.string.problem_not_found
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
                Icon(problem.icon(), null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(problem.short().message(), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 480.dp).padding(top = 16.dp))
            val hint = when {
                block != null -> R.string.repos_org_blocks_hint
                refused && onWeb != null -> R.string.repos_refused_hint
                else -> null
            }
            if (hint != null) Text(
                stringResource(hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 480.dp).padding(top = 4.dp),
            )
            if (block != null) FilledTonalButton(onClick = { links.openUri(block.grant) }, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(R.string.repos_org_grant)) }
            else if (refused && onWeb != null) TextButton(onClick = onWeb, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.open_in_web)) }
            TextButton(onClick = onRetry, modifier = Modifier.padding(top = if (hint == null) 8.dp else 0.dp)) { Text(stringResource(R.string.retry)) }
        }
    }
}

/** something is shown already, only the reload failed */
@Composable
fun ProblemLine(problem: Problem, modifier: Modifier = Modifier, onRetry: () -> Unit) {
    Row(modifier.widthIn(max = ReadableWidth).fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(problem.short().message(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
        TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
    }
}
