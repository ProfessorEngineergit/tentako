package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.core.DeviceFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.LaunchedEffect
import android.widget.Toast
import android.os.Build
import android.content.ClipboardManager
import android.content.ClipData
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.rotate
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SignInScreen(main: MainViewModel, modifier: Modifier = Modifier, adding: Boolean = false) {
    // GitHub Enterprise Server: token only, browser sign-in needs an app registered on that server
    var enterprise by rememberSaveable { mutableStateOf(false) }
    var server by rememberSaveable { mutableStateOf("") }
    // for people who prefer a token, and for servers of their own
    var byToken by rememberSaveable { mutableStateOf(!main.canUseBrowserSignIn || main.tokenDraft.isNotEmpty()) }
    // from the demo or as a guest it is the first one
    val another = adding && AppGraph.session.state.collectAsStateWithLifecycle().value == Session.Kind.ACCOUNT
    val serverKnown = !enterprise || Hosts.normalize(server) != null
    val ready = main.tokenDraft.isNotBlank() && serverKnown && !main.signingIn
    val submit = { if (ready) main.useToken(main.tokenDraft, server.takeIf { enterprise }) }
    Column(
        // runs behind the system bars, only the content keeps clear of them
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding().veilStatusBar()
            .verticalScroll(rememberScrollState()).safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Lockup(mark = 80.dp)
        Text(stringResource(R.string.tagline), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)

        val code = main.deviceCode
        if (code != null) {
            CodeSteps(code, main, another)
            return@Column
        }
        if (main.canUseBrowserSignIn) {
            Button(onClick = main::signInWithBrowser, enabled = !main.signingIn, modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()) { Text(stringResource(R.string.sign_in)) }
            if (another) OtherAccountHint()
            listOf(R.string.signin_browser_how, R.string.signin_browser_why).forEach {
                Text(
                    stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 480.dp),
                )
            }
        }
        if (main.signingIn) LoadingIndicator()
        main.signInError?.let { Text(it.message(), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
        if (!adding) Row(Modifier.widthIn(max = 480.dp).fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = main::startDemo, modifier = Modifier.weight(1f).fillMaxHeight()) { Text(stringResource(R.string.try_demo), textAlign = TextAlign.Center) }
            FilledTonalButton(onClick = main::startGuest, modifier = Modifier.weight(1f).fillMaxHeight()) { Text(stringResource(R.string.guest_browse), textAlign = TextAlign.Center) }
        }
        if (main.canUseBrowserSignIn) TextButton(
            onClick = { byToken = !byToken },
            modifier = Modifier.semantics { if (byToken) collapse { byToken = false; true } else expand { byToken = true; true } },
        ) {
            Text(stringResource(R.string.signin_other))
            Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.padding(start = 4.dp).rotate(if (byToken) 180f else 0f))
        }
        if (byToken) {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.signin_how_title), style = MaterialTheme.typography.titleSmall)
                    Text("1. " + stringResource(R.string.signin_how_1), style = MaterialTheme.typography.bodyMedium)
                    Text("2. " + stringResource(R.string.signin_how_2), style = MaterialTheme.typography.bodyMedium)
                    Text("3. " + stringResource(R.string.signin_how_3), style = MaterialTheme.typography.bodyMedium)
                    FilledTonalButton(enabled = serverKnown, onClick = {
                        // a second account may live elsewhere than the active one
                        val base = Hosts.normalize(server.takeIf { enterprise }) ?: Hosts.DOTCOM_WEB
                        main.webLink = base + NEW_TOKEN_PATH
                    }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(stringResource(R.string.create_token)) }
                }
            }
            Column(Modifier.widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    shape = MaterialTheme.shapes.extraLarge, colors = softFieldColors(),
                    value = main.tokenDraft,
                    onValueChange = { main.tokenDraft = it.oneLine() },
                    label = { Text(stringResource(R.string.token_label)) },
                    supportingText = { Text(stringResource(R.string.token_help)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false, keyboardType = KeyboardType.Password,
                        imeAction = if (enterprise) ImeAction.Next else ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                        .toggleable(enterprise, role = androidx.compose.ui.semantics.Role.Switch) { enterprise = it }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.signin_enterprise), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    androidx.compose.material3.Switch(enterprise, null)
                }
                if (enterprise) TextField(
                    shape = MaterialTheme.shapes.extraLarge, colors = softFieldColors(),
                    value = server, onValueChange = { server = it.oneLine() },
                    label = { Text(stringResource(R.string.signin_enterprise_server)) },
                    supportingText = { Text(stringResource(if (server.isNotBlank() && !serverKnown) R.string.signin_enterprise_invalid else R.string.signin_enterprise_help)) },
                    isError = server.isNotBlank() && !serverKnown,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { submit() }, enabled = ready, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.use_token)) }
            }
        }
    }
}

private const val NEW_TOKEN_PATH = "/settings/tokens/new?description=Tentako&scopes=notifications,repo,read:org,user,gist,workflow,security_events,project"

@Composable
private fun OtherAccountHint() = Text(
    stringResource(R.string.signin_other_account), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 480.dp),
)

/** the code is on the clipboard before anybody has to ask for it */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CodeSteps(code: DeviceFlow.Code, main: MainViewModel, another: Boolean) {
    if (main.signInConfirmed) {
        LoadingIndicator()
        Text(stringResource(R.string.signin_confirmed), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        return
    }
    val context = LocalContext.current
    val copy = { context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("GitHub code", code.userCode)) }
    // once per code, turning the phone must not overwrite what was copied since
    var copied by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(code.userCode) { if (copied != code.userCode) { copy(); copied = code.userCode } }
    var opened by rememberSaveable(code.userCode) { mutableStateOf(false) }
    val network by AppGraph.connectivity.state.collectAsStateWithLifecycle()
    Text(stringResource(R.string.enter_code))
    SelectionContainer { Text(code.userCode, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold) }
    Text(stringResource(R.string.signin_code_copied), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
    if (another) OtherAccountHint()
    Button(onClick = { copy(); opened = true; main.webLink = code.verificationUri }, modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()) { Text(stringResource(R.string.open_github)) }
    FilledTonalButton(onClick = {
        copy()
        // newer versions show it themselves
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.signin_code_copied, Toast.LENGTH_SHORT).show()
    }, modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()) { Text(stringResource(R.string.signin_copy_code)) }
    LoadingIndicator()
    Text(
        stringResource(if (network.online) R.string.signin_waiting else R.string.signin_waiting_offline),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
    if (opened) Text(
        stringResource(R.string.signin_not_found), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 480.dp),
    )
    TextButton(onClick = main::cancelSignIn) { Text(stringResource(R.string.cancel)) }
}
