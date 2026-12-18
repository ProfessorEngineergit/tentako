package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SignInScreen(main: MainViewModel, modifier: Modifier = Modifier, adding: Boolean = false) {
    // Deliberately not saved across process death: the token stays out of the saved state.
    var token by remember { mutableStateOf("") }
    Column(
        modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.tagline), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)

        val code = main.deviceCode
        if (code != null) {
            Text(stringResource(R.string.enter_code))
            SelectionContainer { Text(code.userCode, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold) }
            Button(onClick = { main.webLink = code.verificationUri }) { Text(stringResource(R.string.open_github)) }
            LoadingIndicator()
            TextButton(onClick = main::cancelSignIn) { Text(stringResource(R.string.cancel)) }
            return@Column
        }
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.signin_how_title), style = MaterialTheme.typography.titleSmall)
                Text("1. " + stringResource(R.string.signin_how_1), style = MaterialTheme.typography.bodyMedium)
                Text("2. " + stringResource(R.string.signin_how_2), style = MaterialTheme.typography.bodyMedium)
                Text("3. " + stringResource(R.string.signin_how_3), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (main.canUseBrowserSignIn) {
            Button(onClick = main::signInWithBrowser, enabled = !main.signingIn) { Text(stringResource(R.string.sign_in)) }
        }
        Column(Modifier.widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextField(
                shape = MaterialTheme.shapes.extraLarge, colors = softFieldColors(),
                value = token,
                onValueChange = { token = it },
                label = { Text(stringResource(R.string.token_label)) },
                supportingText = { Text(stringResource(R.string.token_help)) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FilledTonalButton(
                onClick = { main.useToken(token) },
                enabled = token.isNotBlank() && !main.signingIn,
                modifier = Modifier.align(Alignment.End),
            ) { Text(stringResource(R.string.use_token)) }
            FilledTonalButton(onClick = { main.webLink = NEW_TOKEN }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.create_token)) }
        }
        if (main.signingIn) LoadingIndicator()
        main.signInError?.let { Text(it.message(), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
        if (!adding) TextButton(onClick = main::startDemo) { Text(stringResource(R.string.try_demo)) }
    }
}

private const val NEW_TOKEN = "https://github.com/settings/tokens/new?description=Tentako&scopes=notifications,repo,read:org,user,gist,workflow,security_events,project"
