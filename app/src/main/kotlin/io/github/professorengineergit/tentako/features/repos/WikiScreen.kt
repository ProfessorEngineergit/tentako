package io.github.professorengineergit.tentako.features.repos

import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.Icons
import io.github.professorengineergit.tentako.ui.PageButtons
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.underBars
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ProvideAnchors
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons

/** sidebar empty if the wiki has none */
data class WikiPage(val markdown: String, val sidebar: String)

/** no wiki API, but pages come as raw Markdown. [[Page]] and relative links get rewritten to open here */
object Wiki {
    fun slug(page: String) = page.trim().replace(' ', '-')
    fun title(page: String) = page.replace('-', ' ')
    fun web(repo: String, page: String?) = "${Hosts.web}/$repo/wiki" + (page?.let { "/" + slug(it) } ?: "")
    // a server's wikis are only on its website, its token must not go to github.com
    private fun raw(repo: String, file: String) = if (Hosts.enterprise) "${Hosts.web}/raw/wiki/$repo/$file" else "https://raw.githubusercontent.com/wiki/$repo/$file"

    private val wikiLink = Regex("""\[\[([^\]|]+)(?:\|([^\]]+))?]]""")
    private val mdLink = Regex("""(!?)\[([^\]]*)]\(([^)\s]+)([^)]*)\)""")

    private val fence = Regex("^\\s{0,3}(```|~~~)")

    /** code stays as it is, shell tests look like links */
    fun links(markdown: String, repo: String): String {
        var code = false
        return markdown.split('\n').joinToString("\n") { line ->
            if (fence.containsMatchIn(line)) line.also { code = !code }
            else if (code) line
            else line.split('`').mapIndexed { i, part -> if (i % 2 == 1) part else prose(part, repo) }.joinToString("`")
        }
    }

    private fun prose(markdown: String, repo: String): String {
        val withWiki = wikiLink.replace(markdown) { m ->
            // both [[Page]] and [[Text|Page]]
            val (text, page) = m.groupValues[2].takeIf { it.isNotEmpty() }?.let { m.groupValues[1] to it } ?: (m.groupValues[1] to m.groupValues[1])
            if (page.contains('.') && page.substringAfterLast('.').lowercase() in setOf("png", "jpg", "jpeg", "gif", "svg", "webp")) "![$text](${raw(repo, page.trim())})"
            else "[${text.trim()}](${web(repo, page)})"
        }
        return mdLink.replace(withWiki) { m ->
            val (bang, text, target, rest) = m.destructured
            val relative = !target.contains("://") && !target.startsWith("#") && !target.startsWith("/") && !target.startsWith("mailto:")
            when {
                !relative -> m.value
                bang.isNotEmpty() -> "![$text](${raw(repo, target)}$rest)"
                else -> "[$text](${web(repo, target.removeSuffix(".md"))}$rest)"
            }
        }
    }

    suspend fun load(repo: String, page: String?): Loaded<WikiPage?> {
        val now = System.currentTimeMillis()
        if (AppGraph.session.demo) {
            val text = "# ${title(page ?: "Home")}\n\nInk turns Markdown into Compose. See [[Installation]] and [[Getting started|Usage]]."
            return Loaded(WikiPage(links(text, repo), links("* [[Home]]\n* [[Installation]]\n* [[Usage]]", repo)), now, null)
        }
        if (Hosts.enterprise) throw GitHubException(404, "Not Found")
        val signedIn = AppGraph.session.token != null
        val text = AppGraph.fetchText(raw(repo, slug(page ?: "Home") + ".md"), signedIn) ?: return Loaded(null, now, null)
        val sidebar = runCatching { AppGraph.fetchText(raw(repo, "_Sidebar.md"), signedIn) }.getOrNull().orEmpty()
        return Loaded(WikiPage(links(text, repo), links(sidebar, repo)), now, null)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WikiScreen(repo: String, page: String?, main: MainViewModel) {
    val model: LoadModel<WikiPage?> = viewModel(key = "repos:wiki:$repo:$page") { LoadModel { Wiki.load(repo, page) } }
    val state by model.state.collectAsStateWithLifecycle()
    var pages by rememberSaveable { mutableStateOf(false) }
    val wiki = state.loaded?.value
    val sidebar = wiki?.sidebar.orEmpty()
    val mayEdit = viewModel(key = RepoModels.repoKey(repo)) { RepoModels.repo(repo) }.state.collectAsStateWithLifecycle().value.loaded?.value.takesChanges()
    ScreenScaffold(
        Wiki.title(page ?: "Home"), main, subtitle = stringResource(R.string.repos_wiki_of, repo),
        actions = {
            if (mayEdit && wiki != null) IconButton(onClick = { main.webLink = Wiki.web(repo, page ?: "Home") + "/_edit" }) { Icon(Icons.Outlined.Edit, stringResource(R.string.repos_edit)) }
            if (sidebar.isNotBlank()) IconButton(onClick = { pages = true }) { Icon(RepoIcons.Wiki, stringResource(R.string.repos_wiki_pages)) }
            IconButton(onClick = { main.webLink = Wiki.web(repo, page) }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }
        },
    ) { padding ->
        Loadable(model, Modifier.underBars(padding), onWeb = { main.webLink = Wiki.web(repo, page) }) { wiki ->
            val scroll = rememberScrollState()
            if (wiki == null) EmptyState(RepoIcons.Wiki, stringResource(R.string.repos_wiki_missing), action = stringResource(R.string.open_in_web)) { main.webLink = Wiki.web(repo, page) }
            else ProvideAnchors(scroll) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 12.dp).padding(bottom = LocalCoveredEnd.current)) { MarkdownText(wiki.markdown, repository = repo) }
                PageButtons(scroll)
            }
        }
    }
    if (pages) {
        ModalBottomSheet(onDismissRequest = { pages = false }) {
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.repos_wiki_pages), style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                MarkdownText(sidebar, repository = repo)
            }
        }
    }
}
