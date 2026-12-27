package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.WorkItem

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
    /** GitHub includes open PRs in this */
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
    val hasPulls: Boolean = true,
) {
    val summary get() = RepoSummary(fullName, description, language, stars, forks, pushedAt ?: 0, isPrivate, isFork, archived, ownerAvatar)
    val webUrl get() = "${Hosts.web}/$fullName"
}

enum class EntryType { DIR, FILE, SYMLINK, SUBMODULE }

data class Entry(val name: String, val path: String, val type: EntryType, val size: Long, val sha: String)

/** [bytes] null when over the contents API's 1 MB limit */
data class FileBlob(
    val name: String,
    val path: String,
    val size: Long,
    val sha: String,
    val bytes: ByteArray?,
    val downloadUrl: String?,
    val webUrl: String?,
    val type: EntryType = EntryType.FILE,
    /** of a symlink */
    val target: String? = null,
) {
    override fun equals(other: Any?) = other is FileBlob && other.sha == sha && other.path == path && other.bytes.contentEquals(bytes)
    override fun hashCode() = 31 * sha.hashCode() + path.hashCode()
}

/** the contents API answers both on one URL */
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

/** [apiUrl] works for private repositories too */
data class Asset(val name: String, val size: Long, val downloads: Int, val url: String, val apiUrl: String? = null)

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
    val id: Long = 0,
) {
    val title get() = name?.takeIf { it.isNotBlank() } ?: tag
}

/** [cut]: GitHub left some out */
class FileTree(val paths: List<String>, val cut: Boolean)

data class Branch(val name: String, val sha: String, val protected: Boolean, val detail: RefDetail? = null)

data class Tag(val name: String, val sha: String, val detail: RefDetail? = null)

/** last commit of a branch or tag. [pull] is the open pull request from it */
data class RefDetail(val date: Long, val author: String?, val pull: Int? = null)

data class Person(val login: String, val avatar: String?, val isOrganization: Boolean = false, val contributions: Int? = null, /** when the star was given */ val since: Long? = null)

/** asked to join, has not answered yet */
data class Invited(val id: Long, val person: Person)

data class PullItem(val number: Int, val title: String, val state: ItemState, val author: String, val updatedAt: Long, val draft: Boolean)

/** [matches] are offsets into [text] */
data class Fragment(val text: String, val matches: List<IntRange>)

data class CodeHit(val repo: String, val path: String, val sha: String, val fragments: List<Fragment>, val ref: String = "HEAD") {
    val name get() = path.substringAfterLast('/')
}

/** GitHub stops at 1000 results, whatever [total] says */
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
