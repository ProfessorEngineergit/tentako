package io.github.professorengineergit.tentako.features.repos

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
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons

/** A wiki page and its sidebar (empty when the wiki has none). */
data class WikiPage(val markdown: String, val sidebar: String)

/**
 * GitHub has no API for wikis, but serves their pages as raw Markdown. Links between pages
 * ([[Page]] and relative ones) are turned into wiki links, which open here again.
 */
object Wiki {
    fun slug(page: String) = page.trim().replace(' ', '-')
    fun title(page: String) = page.replace('-', ' ')
    fun web(repo: String, page: String?) = "https://github.com/$repo/wiki" + (page?.let { "/" + slug(it) } ?: "")
    private fun raw(repo: String, file: String) = "https://raw.githubusercontent.com/wiki/$repo/$file"

    private val wikiLink = Regex("""\[\[([^\]|]+)(?:\|([^\]]+))?]]""")
    private val mdLink = Regex("""(!?)\[([^\]]*)]\(([^)\s]+)([^)]*)\)""")

    /** Makes the page's own links work in the app. */
    fun links(markdown: String, repo: String): String {
        val withWiki = wikiLink.replace(markdown) { m ->
            // GitHub accepts both [[Page]] and [[Text|Page]].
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
    val sidebar = state.loaded?.value?.sidebar.orEmpty()
    ScreenScaffold(
        Wiki.title(page ?: "Home"), main, subtitle = stringResource(R.string.repos_wiki_of, repo),
        actions = {
            if (sidebar.isNotBlank()) IconButton(onClick = { pages = true }) { Icon(RepoIcons.Wiki, stringResource(R.string.repos_wiki_pages)) }
            IconButton(onClick = { main.webLink = Wiki.web(repo, page) }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }
        },
    ) { padding ->
        Loadable(model, Modifier.padding(padding), onWeb = { main.webLink = Wiki.web(repo, page) }) { wiki ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
                if (wiki == null) {
                    Text(stringResource(R.string.repos_wiki_missing))
                } else {
                    MarkdownText(wiki.markdown, repository = repo)
                }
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
