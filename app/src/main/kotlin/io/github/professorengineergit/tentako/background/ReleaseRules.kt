package io.github.professorengineergit.tentako.background

import io.github.professorengineergit.tentako.core.GitHubApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

data class WatchedRelease(val repo: String, val tag: String, val name: String, val pre: Boolean, val publishedAt: Long, val url: String) {
    val id: String get() = "$repo@$tag"
}

// no Android deps, testable
object ReleaseRules {
    const val MAX_PER_CHECK = 20

    /** a release can show up in the answer a little after its publish time */
    const val OVERLAP_MS = 60 * 60 * 1000L

    data class Decision(
        /** newest first */
        val post: List<WatchedRelease>,
        /** release id -> publish time, persist for the next check */
        val seen: Map<String, Long>,
        /** new ones beyond [MAX_PER_CHECK], only counted */
        val more: Int = 0,
    )

    /** [startedAt]: when watching was turned on, nothing older is news */
    fun decide(found: List<WatchedRelease>, startedAt: Long, lastCheck: Long, seen: Map<String, Long>, preReleases: Boolean, now: Long): Decision {
        val since = maxOf(startedAt, lastCheck - OVERLAP_MS)
        val fresh = found.distinctBy { it.id }.filter { it.publishedAt > since && it.id !in seen && (preReleases || !it.pre) }
        val keep = (seen + fresh.associate { it.id to it.publishedAt }).filterValues { it > now - 2 * OVERLAP_MS || it > since }
        return Decision(fresh.sortedByDescending { it.publishedAt }.take(MAX_PER_CHECK), keep, (fresh.size - MAX_PER_CHECK).coerceAtLeast(0))
    }

    /** releases asked for per repository. Without pre-releases a stable one can sit behind a week of nightlies */
    fun depth(preReleases: Boolean): Int = if (preReleases) 5 else 15

    private const val FIELDS = "pageInfo { hasNextPage endCursor } nodes { ... on Repository { nameWithOwner " +
        "releases(first: \$depth, orderBy: {field: CREATED_AT, direction: DESC}) { nodes { name tagName isPrerelease isDraft publishedAt url } } } }"

    const val STARRED = "query(\$after: String, \$depth: Int!) { viewer { items: starredRepositories(first: 100, after: \$after, orderBy: {field: STARRED_AT, direction: DESC}) { $FIELDS } } }"
    const val LIST = "query(\$id: ID!, \$after: String, \$depth: Int!) { viewer: node(id: \$id) { ... on UserList { items(first: 100, after: \$after) { $FIELDS } } } }"

    @Serializable private data class Answer(val data: Data? = null)
    @Serializable private data class Data(val viewer: Viewer? = null)
    @Serializable private data class Viewer(val items: Items? = null)
    @Serializable private data class Items(val pageInfo: PageInfo = PageInfo(), val nodes: List<Repo?> = emptyList())
    @Serializable private data class PageInfo(val hasNextPage: Boolean = false, val endCursor: String? = null)
    @Serializable private data class Repo(val nameWithOwner: String? = null, val releases: Releases? = null)
    @Serializable private data class Releases(val nodes: List<Release?> = emptyList())
    @Serializable private data class Release(
        val name: String? = null, val tagName: String = "", val isPrerelease: Boolean = false, val isDraft: Boolean = false,
        val publishedAt: String? = null, val url: String = "",
    )

    data class Page(val releases: List<WatchedRelease>, val next: String?)

    fun parsePage(body: String): Page {
        val items = GitHubApi.decoder.decodeFromString<Answer>(body).data?.viewer?.items ?: return Page(emptyList(), null)
        val found = items.nodes.filterNotNull().flatMap { repo ->
            val name = repo.nameWithOwner ?: return@flatMap emptyList()
            repo.releases?.nodes.orEmpty().filterNotNull().mapNotNull { r ->
                val at = r.publishedAt ?: return@mapNotNull null
                if (r.isDraft) null else WatchedRelease(name, r.tagName, r.name.orEmpty(), r.isPrerelease, GitHubApi.time(at), r.url)
            }
        }
        return Page(found, items.pageInfo.endCursor.takeIf { items.pageInfo.hasNextPage })
    }

    @Serializable private data class RestRelease(
        val name: String? = null, @SerialName("tag_name") val tag: String = "", val prerelease: Boolean = false, val draft: Boolean = false,
        @SerialName("published_at") val publishedAt: String? = null, @SerialName("html_url") val url: String = "",
    )

    fun parseRest(repo: String, body: String): List<WatchedRelease> = GitHubApi.decoder.decodeFromString<List<RestRelease>>(body).mapNotNull { r ->
        val at = r.publishedAt ?: return@mapNotNull null
        if (r.draft) null else WatchedRelease(repo, r.tag, r.name.orEmpty(), r.prerelease, GitHubApi.time(at), r.url)
    }

    /** "owner/repo v1.2", with the release's own name when it says more */
    fun title(r: WatchedRelease): String = "${r.repo.substringAfter('/')} ${r.tag}"
}
