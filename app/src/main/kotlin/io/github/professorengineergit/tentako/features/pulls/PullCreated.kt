package io.github.professorengineergit.tentako.features.pulls

import io.github.professorengineergit.tentako.data.AppGraph
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** what comes after creating: reviewers, labels, the draft goes. No screen has to stay open for it */
object PullCreated {
    private val numbers = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** outbox id -> number, since the app started */
    val done: StateFlow<Map<String, Int>> = numbers.asStateFlow()

    private val lock = Mutex()

    // once, whoever comes first. Also picks up what was sent while the app was closed
    private val watching by lazy { AppGraph.scope.launch { AppGraph.outbox.state.collect { check() } } }

    fun watch() {
        watching
        AppGraph.scope.launch { check() }
    }

    fun follow(waiting: CreateWaiting) {
        PullsStore.saveCreating(waiting)
        // it may be gone already
        watch()
    }

    private suspend fun check() = lock.withLock {
        if (PullsData.demo) return@withLock
        val waiting = PullsStore.creating()
        if (waiting.isEmpty()) return@withLock
        for (w in waiting) if (AppGraph.outbox.state.value.none { it.id == w.id }) finish(w)
    }

    private suspend fun finish(w: CreateWaiting) {
        val answer = AppGraph.outbox.results.value[w.id]
        val number = answer?.let { runCatching { Json.parseToJsonElement(it).jsonObject["number"]?.jsonPrimitive?.intOrNull }.getOrNull() } ?: run {
            // sent by another start of the app, or undone. Without an answer from GitHub it waits for the next look
            val made = PullsData.quietly { PullsData.recentPulls(w.into, w.form.base, w.head) } ?: return
            CreateLogic.made(made, PullsData.viewer(), w.since)
        }
        // undone while we were asking
        if (PullsStore.creating().none { it.id == w.id }) return
        PullsStore.dropCreating(w.id)
        if (number == null) return
        val target = "${w.into}#$number"
        if (w.form.reviewers.isNotEmpty()) PullsOutbox.send(
            Change.REVIEWERS, target, "POST", "/repos/${w.into}/pulls/$number/requested_reviewers",
            ReviewPayload.reviewers(w.form.reviewers, emptyList()), idempotent = true,
        )
        if (w.form.labels.isNotEmpty()) PullsOutbox.send(
            Change.LABELS, target, "POST", "/repos/${w.into}/issues/$number/labels",
            buildJsonObject { put("labels", buildJsonArray { w.form.labels.forEach { add(JsonPrimitive(it)) } }) }.toString(), idempotent = true,
        )
        AppGraph.drafts.put(w.draftKey, "")
        numbers.update { it + (w.id to number) }
    }
}
