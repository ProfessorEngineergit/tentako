package io.github.professorengineergit.tentako.features.repos

import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** all via the outbox (undo, survives restarts, waits for network). Demo mode only touches sample data */
object ReposActions {
    private val graph get() = AppGraph
    private val undoMillis get() = graph.settings.value.undoSeconds * 1000L

    fun starTag(repo: String) = "repos:star:$repo"
    fun watchTag(repo: String) = "repos:watch:$repo"
    fun forkTag(repo: String) = "repos:fork:$repo"
    fun branchTag(repo: String) = "repos:branch:$repo"

    /** after pending changes; null if none */
    fun pendingStar(items: List<Outbox.Pending>, repo: String): Boolean? =
        items.lastOrNull { it.tag == starTag(repo) && it.error == null }?.let { it.method == "PUT" }

    // pending, then sent but not loaded yet, else null
    fun shownStar(items: List<Outbox.Pending>, sent: List<io.github.professorengineergit.tentako.data.Freshness.Delivered>, repo: String, loadedAt: Long?): Boolean? =
        pendingStar(items, repo) ?: sent.lastOrNull { it.item.tag == starTag(repo) && it.at > (loadedAt ?: 0) }?.let { it.item.method == "PUT" }

    fun shownWatch(items: List<Outbox.Pending>, sent: List<io.github.professorengineergit.tentako.data.Freshness.Delivered>, repo: String, loadedAt: Long?): WatchState? =
        pendingWatch(items, repo) ?: sent.lastOrNull { it.item.tag == watchTag(repo) && it.at > (loadedAt ?: 0) }?.let { pendingWatch(listOf(it.item), repo) }

    fun pendingWatch(items: List<Outbox.Pending>, repo: String): WatchState? =
        items.lastOrNull { it.tag == watchTag(repo) && it.error == null }?.let {
            when {
                it.method == "DELETE" -> WatchState.PARTICIPATING
                it.body?.contains("\"ignored\":true") == true -> WatchState.IGNORING
                else -> WatchState.ALL
            }
        }

    fun star(repo: String, on: Boolean) {
        if (graph.session.demo) {
            if (on) ReposDemo.starred += repo else ReposDemo.starred -= repo
            Starred.learn(Starred.account(), listOf(repo), on, System.currentTimeMillis())
            return
        }
        // newer tap replaces an unsent older one
        graph.outbox.state.value.filter { it.tag == starTag(repo) && it.error == null }.forEach { graph.outbox.cancel(it.id) }
        val pending = graph.outbox.add(
            Outbox.Kind.REQUEST, undoMillis, method = if (on) "PUT" else "DELETE", path = "/user/starred/$repo", tag = starTag(repo),
        )
        undoSnack(if (on) R.string.repos_snack_starred else R.string.repos_snack_unstarred, pending.id)
    }

    fun watch(repo: String, state: WatchState) {
        if (graph.session.demo) {
            ReposDemo.watching[repo] = state
            return
        }
        graph.outbox.state.value.filter { it.tag == watchTag(repo) && it.error == null }.forEach { graph.outbox.cancel(it.id) }
        val pending = when (state) {
            WatchState.PARTICIPATING -> graph.outbox.add(Outbox.Kind.REQUEST, undoMillis, method = "DELETE", path = "/repos/$repo/subscription", tag = watchTag(repo))
            else -> graph.outbox.add(
                Outbox.Kind.REQUEST, undoMillis, method = "PUT", path = "/repos/$repo/subscription",
                body = buildJsonObject { put("subscribed", state == WatchState.ALL); put("ignored", state == WatchState.IGNORING) }.toString(),
                tag = watchTag(repo),
            )
        }
        undoSnack(R.string.repos_snack_watch, pending.id)
    }

    /** GitHub returns the existing fork, so sending twice is harmless */
    fun fork(repo: String, organization: String? = null, name: String? = null): Outbox.Pending? {
        if (graph.session.demo) return null
        return graph.outbox.add(Outbox.Kind.REQUEST, 0, method = "POST", path = "/repos/$repo/forks", body = forkBody(organization, name), tag = forkTag(repo))
    }

    /** null = your own account and the same name */
    internal fun forkBody(organization: String?, name: String?): String = buildJsonObject {
        organization?.let { put("organization", it) }
        name?.let { put("name", it) }
    }.toString()

    fun syncTag(repo: String) = "repos:sync:$repo"

    /** merges the parent's branch into the fork, like the sync fork button */
    fun syncFork(repo: String, branch: String): Outbox.Pending? {
        if (graph.session.demo) return null
        return graph.outbox.add(
            Outbox.Kind.REQUEST, 0, method = "POST", path = "/repos/$repo/merge-upstream",
            body = buildJsonObject { put("branch", branch) }.toString(),
            tag = syncTag(repo),
        )
    }

    fun createBranch(repo: String, name: String, sha: String) {
        if (graph.session.demo) {
            ReposDemo.extraBranches.getOrPut(repo) { mutableListOf() } += Branch(name, sha, false)
            ReposDemo.deletedBranches -= "$repo:$name"
            return
        }
        val body = buildJsonObject { put("ref", "refs/heads/$name"); put("sha", sha) }.toString()
        val pending = graph.outbox.add(
            Outbox.Kind.REQUEST, undoMillis, method = "POST", path = "/repos/$repo/git/refs", body = body, idempotent = false, tag = branchTag(repo),
        )
        undoSnack(R.string.repos_snack_branch_created, pending.id, name)
    }

    fun deleteBranch(repo: String, name: String) {
        if (graph.session.demo) {
            ReposDemo.deletedBranches += "$repo:$name"
            return
        }
        val pending = graph.outbox.add(
            Outbox.Kind.REQUEST, undoMillis, method = "DELETE", path = "/repos/$repo/git/refs/heads/${RepoPaths.encodePath(name)}",
            tag = branchTag(repo),
        )
        undoSnack(R.string.repos_snack_branch_deleted, pending.id, name)
    }

    /** pending creates (true) / deletes (false), to show them right away */
    fun pendingBranches(items: List<Outbox.Pending>, repo: String): List<Pair<String, Boolean>> =
        items.filter { it.tag == branchTag(repo) && it.error == null }.mapNotNull { item ->
            when (item.method) {
                "POST" -> item.body?.let { Regex("refs/heads/([^\"]+)").find(it)?.groupValues?.get(1) }?.let { it to true }
                "DELETE" -> item.path?.substringAfter("/git/refs/heads/")?.let { java.net.URLDecoder.decode(it, "UTF-8") to false }
                else -> null
            }
        }

    /** null [id]: all of this repository */
    fun releaseTag(repo: String, id: Long?) = "repos:release:$repo:${id ?: ""}"

    /** with what is on its way or arrived after loading, null once it is deleted */
    fun shownRelease(release: Release, items: List<Outbox.Pending>, sent: List<Freshness.Delivered>, repo: String, loadedAt: Long?): Release? {
        val tag = releaseTag(repo, release.id)
        val changes = sent.filter { it.item.tag == tag && it.at > (loadedAt ?: 0) }.map { it.item } + items.filter { it.tag == tag && it.error == null }
        return changes.fold(release as Release?) { now, item ->
            val o = item.body?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
            when {
                item.method == "DELETE" -> null
                now == null || o == null -> now
                else -> now.copy(
                    name = o["name"]?.jsonPrimitive?.contentOrNull ?: now.name, body = o["body"]?.jsonPrimitive?.contentOrNull ?: now.body,
                    prerelease = o["prerelease"]?.jsonPrimitive?.booleanOrNull ?: now.prerelease, draft = o["draft"]?.jsonPrimitive?.booleanOrNull ?: now.draft,
                )
            }
        }
    }

    fun editRelease(repo: String, release: Release, body: JsonObject, onUndo: () -> Unit) {
        if (body.isNotEmpty()) sendRelease(repo, release, "PATCH", body, R.string.repos_snack_release_saving, onUndo)
    }

    fun publishRelease(repo: String, release: Release) =
        sendRelease(repo, release, "PATCH", buildJsonObject { put("draft", false) }, R.string.repos_snack_release_publishing)

    /** false when nothing will be deleted */
    fun deleteRelease(repo: String, release: Release) = sendRelease(repo, release, "DELETE", null, R.string.repos_snack_release_deleting)

    private fun sendRelease(repo: String, release: Release, method: String, body: JsonObject?, text: Int, onUndo: () -> Unit = {}): Boolean {
        if (graph.session.demo) {
            Snacks.show(Snack(R.string.repos_demo_not_sent))
            return false
        }
        val pending = graph.outbox.add(
            Outbox.Kind.REQUEST, undoMillis, method = method, path = "/repos/$repo/releases/${release.id}", body = body?.toString(), tag = releaseTag(repo, release.id),
        )
        undoSnack(text, pending.id, release.title, onUndo)
        return true
    }

    private fun undoSnack(text: Int, id: String, arg: String? = null, onUndo: () -> Unit = {}) {
        Snacks.show(
            Snack(text, listOfNotNull(arg), action = if (undoMillis > 0) R.string.undo else null) {
                if (graph.outbox.cancel(id) == null) Snacks.show(Snack(R.string.too_late_to_undo)) else onUndo()
            },
        )
    }
}
