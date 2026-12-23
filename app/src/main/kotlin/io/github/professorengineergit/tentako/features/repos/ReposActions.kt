package io.github.professorengineergit.tentako.features.repos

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
    fun fork(repo: String): Outbox.Pending? {
        if (graph.session.demo) return null
        return graph.outbox.add(Outbox.Kind.REQUEST, 0, method = "POST", path = "/repos/$repo/forks", body = "{}", tag = forkTag(repo))
    }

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

    private fun undoSnack(text: Int, id: String, arg: String? = null) {
        Snacks.show(
            Snack(text, listOfNotNull(arg), action = if (undoMillis > 0) R.string.undo else null) {
                if (graph.outbox.cancel(id) == null) Snacks.show(Snack(R.string.too_late_to_undo))
            },
        )
    }
}
