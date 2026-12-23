package io.github.professorengineergit.tentako.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.features.repos.Avatar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSheet(main: MainViewModel) {
    if (!main.accountSheet) return
    val accounts by AppGraph.session.accounts.collectAsStateWithLifecycle()
    val active by AppGraph.session.active.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = { main.accountSheet = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = LocalWindowShape.current.low)) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
        Text(
            stringResource(R.string.accounts_title), style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        GroupCard {
            accounts.forEach { login ->
                val name = if (login == Session.UNKNOWN) stringResource(R.string.accounts_unknown) else Session.loginOf(login)
                ListItem(
                    headlineContent = { Text(name) },
                    supportingContent = run {
                        val server = AppGraph.session.serverOf(login)?.removePrefix("https://")
                        val lines = listOfNotNull(
                            if (login == active) stringResource(R.string.accounts_active) else null,
                            server?.let { stringResource(R.string.accounts_server, it) },
                        )
                        if (lines.isEmpty()) null else ({ Text(lines.joinToString(" · ")) })
                    },
                    leadingContent = { Avatar(name, null, 40.dp) },
                    trailingContent = if (login == active) ({ Icon(TentakoIcons.Done, null, tint = MaterialTheme.colorScheme.primary) }) else null,
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable {
                        if (login == active) main.accountSheet = false
                        else if (!AppGraph.switchAccount(login)) Snacks.show(Snack(R.string.accounts_wait_for_outbox))
                    },
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.accounts_add)) },
                leadingContent = { Icon(Icons.Outlined.Add, null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { main.accountSheet = false; main.addingAccount = true },
            )
        }
        Text(
            stringResource(R.string.accounts_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
        )
        Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun AddAccountScreen(main: MainViewModel) {
    if (!main.addingAccount) return
    val close = { main.cancelSignIn(); main.addingAccount = false }
    BackHandler { close() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box {
            SignInScreen(main, adding = true)
            IconButton(onClick = close, modifier = Modifier.safeDrawingPadding().padding(4.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
            }
        }
    }
}
