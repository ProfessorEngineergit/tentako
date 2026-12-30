package io.github.professorengineergit.tentako.features.people

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader

@Composable
fun PeopleSettingsScreen(main: MainViewModel) {
    val o by PeopleSettings.state.collectAsStateWithLifecycle()
    ScreenScaffold(stringResource(R.string.people_markdown_settings), main) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            SectionHeader(stringResource(R.string.feed_title))
            Toggle(R.string.feed_finds, R.string.feed_finds_summary, o.feedFinds) { v -> PeopleSettings.update { it.copy(feedFinds = v) } }
            SectionHeader(stringResource(R.string.people_settings_markdown))
            Toggle(R.string.people_set_mermaid, R.string.people_set_mermaid_summary, o.mermaid) { v -> PeopleSettings.update { it.copy(mermaid = v) } }
            Toggle(R.string.people_set_diagrams_on_tap, R.string.people_set_diagrams_on_tap_summary, o.diagramsOnTap, enabled = o.mermaid) { v ->
                PeopleSettings.update { it.copy(diagramsOnTap = v) }
            }
            Toggle(R.string.people_set_math, R.string.people_set_math_summary, o.math) { v -> PeopleSettings.update { it.copy(math = v) } }
            Toggle(R.string.people_set_smart, R.string.people_set_smart_summary, o.smartText) { v -> PeopleSettings.update { it.copy(smartText = v) } }
            SectionHeader(stringResource(R.string.preview))
            Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { MarkdownText(SAMPLE, repository = "example/ink", translate = false) }
            SectionHeader(stringResource(R.string.people_settings_profiles))
            Toggle(R.string.people_set_contributions, null, o.showContributions) { v -> PeopleSettings.update { it.copy(showContributions = v) } }
            Toggle(R.string.people_set_readme, R.string.people_set_readme_summary, o.showProfileReadme) { v -> PeopleSettings.update { it.copy(showProfileReadme = v) } }
            SectionHeader(stringResource(R.string.people_gists))
            Toggle(R.string.people_set_wrap, null, o.wrapCode) { v -> PeopleSettings.update { it.copy(wrapCode = v) } }
        }
    }
}

@Composable
private fun Toggle(@StringRes title: Int, @StringRes summary: Int?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) = ListItem(
    headlineContent = { Text(stringResource(title)) },
    supportingContent = summary?.let { { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) } },
    trailingContent = { Switch(checked, onChange, enabled = enabled) },
)

private val SAMPLE = """
    > [!NOTE]
    > Fixed in #42, thanks @coral :tada:

    Euler: ${'$'}e^{i\pi} + 1 = 0${'$'}

    ${'$'}${'$'}\int_{-\infty}^{\infty} e^{-x^2}\,dx = \sqrt{\pi}${'$'}${'$'}

    ```mermaid
    graph LR
      A[Write] --> B[Preview] --> C((Send))
    ```
""".trimIndent()
