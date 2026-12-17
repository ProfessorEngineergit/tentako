package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.WorkItem

/** A repository in a list: search results, your repositories, starred. */
data class RepoSummary(
    val fullName: String,
    val description: String?,
    val language: String?,
    val stars: Int,
    val forks: Int,
    val updatedAt: Long,
    val isPrivate: Boolean = false,
    val isFork: Boolean = false,
    val archived: Boolean = false,
    val ownerAvatar: String? = null,
)

/** Everything the repository screen shows in its header. */
data class Repo(
    val fullName: String,
    val owner: String,
    val ownerAvatar: String?,
    val description: String?,
    val homepage: String?,
    val topics: List<String>,
    val license: String?,
    val stars: Int,
    val forks: Int,
    val watchers: Int,
    /** GitHub counts open pull requests here too. */
    val openIssues: Int,
    val defaultBranch: String,
    val language: String?,
    val isPrivate: Boolean,
    val isFork: Boolean,
    val parent: String?,
    val archived: Boolean,
    val hasIssues: Boolean,
    val hasWiki: Boolean,
    val hasDiscussions: Boolean,
    val canPush: Boolean,
    val isAdmin: Boolean,
    val pushedAt: Long?,
) {
    val summary get() = RepoSummary(fullName, description, language, stars, forks, pushedAt ?: 0, isPrivate, isFork, archived, ownerAvatar)
    val webUrl get() = "https://github.com/$fullName"
}

enum class EntryType { DIR, FILE, SYMLINK, SUBMODULE }

data class Entry(val name: String, val path: String, val type: EntryType, val size: Long, val sha: String)

/** A file's contents. [bytes] is null when the file is too large for the contents API (over 1 MB). */
data class FileBlob(
    val name: String,
    val path: String,
    val size: Long,
    val sha: String,
    val bytes: ByteArray?,
    val downloadUrl: String?,
    val webUrl: String?,
) {
    override fun equals(other: Any?) = other is FileBlob && other.sha == sha && other.path == path && other.bytes.contentEquals(bytes)
    override fun hashCode() = 31 * sha.hashCode() + path.hashCode()
}

/** A folder's entries or a file: the contents API answers both under one address. */
sealed interface Contents {
    data class Folder(val entries: List<Entry>) : Contents
    data class File(val blob: FileBlob) : Contents
}

data class CommitItem(
    val sha: String,
    val message: String,
    val authorName: String,
    val authorLogin: String?,
    val authorAvatar: String?,
    val date: Long,
    val verified: Boolean,
) {
    val title get() = message.substringBefore('\n')
}

data class Asset(val name: String, val size: Long, val downloads: Int, val url: String)

data class Release(
    val tag: String,
    val name: String?,
    val body: String,
    val draft: Boolean,
    val prerelease: Boolean,
    val publishedAt: Long?,
    val author: String?,
    val assets: List<Asset>,
    val webUrl: String,
) {
    val title get() = name?.takeIf { it.isNotBlank() } ?: tag
}

data class Branch(val name: String, val sha: String, val protected: Boolean)

data class Tag(val name: String, val sha: String)

data class Person(val login: String, val avatar: String?, val isOrganization: Boolean = false, val contributions: Int? = null)

data class PullItem(val number: Int, val title: String, val state: ItemState, val author: String, val updatedAt: Long, val draft: Boolean)

/** A stretch of a file that matched a code search; [matches] are positions inside [text]. */
data class Fragment(val text: String, val matches: List<IntRange>)

data class CodeHit(val repo: String, val path: String, val sha: String, val fragments: List<Fragment>, val ref: String = "HEAD") {
    val name get() = path.substringAfterLast('/')
}

/** One page of a search. GitHub stops at 1000 results, whatever [total] says. */
data class SearchPage<T>(val total: Int, val incomplete: Boolean, val items: List<T>)

sealed interface SearchHit {
    data class RepoHit(val repo: RepoSummary) : SearchHit
    data class IssueHit(val item: WorkItem) : SearchHit
    data class Code(val hit: CodeHit) : SearchHit
    data class User(val person: Person) : SearchHit
    data class Commit(val repo: String, val commit: CommitItem) : SearchHit
    data class Discussion(val d: io.github.professorengineergit.tentako.features.people.DiscussionSummary) : SearchHit
}

enum class WatchState { PARTICIPATING, ALL, IGNORING }
