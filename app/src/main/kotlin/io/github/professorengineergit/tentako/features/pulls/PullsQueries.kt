package io.github.professorengineergit.tentako.features.pulls

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** stuff REST can't do: resolve threads, viewed files, drafts, auto-merge */
object PullsQueries {
    val META = """query(${'$'}owner: String!, ${'$'}name: String!, ${'$'}number: Int!) {
  repository(owner: ${'$'}owner, name: ${'$'}name) { pullRequest(number: ${'$'}number) {
    reviewThreads(first: 100) { nodes { id isResolved isOutdated viewerCanResolve viewerCanUnresolve comments(first: 1) { nodes { databaseId } } } }
    files(first: 100) { nodes { path viewerViewedState } }
  } }
}"""

    val ROLLUP = """query(${'$'}owner: String!, ${'$'}name: String!, ${'$'}number: Int!) {
  repository(owner: ${'$'}owner, name: ${'$'}name) { pullRequest(number: ${'$'}number) {
    commits(last: 100) { nodes { commit { oid statusCheckRollup { state } } } }
  } }
}"""

    fun variables(repository: String, number: Int): JsonObject = buildJsonObject {
        put("owner", repository.substringBefore('/'))
        put("name", repository.substringAfter('/'))
        put("number", number)
    }

    /** body for the outbox, which posts it to /graphql */
    fun mutation(name: String, input: JsonObject): String = buildJsonObject {
        put("query", "mutation(\$input: ${name.replaceFirstChar { it.uppercase() }}Input!) { $name(input: \$input) { clientMutationId } }")
        put("variables", buildJsonObject { put("input", input) })
    }.toString()

    fun viewed(pullId: String, path: String, viewed: Boolean) = mutation(
        if (viewed) "markFileAsViewed" else "unmarkFileAsViewed",
        buildJsonObject {
            put("pullRequestId", pullId)
            put("path", path)
        },
    )

    fun resolve(threadId: String, resolve: Boolean) = mutation(
        if (resolve) "resolveReviewThread" else "unresolveReviewThread",
        buildJsonObject { put("threadId", threadId) },
    )

    fun draft(pullId: String, toDraft: Boolean) = mutation(
        if (toDraft) "convertPullRequestToDraft" else "markPullRequestReadyForReview",
        buildJsonObject { put("pullRequestId", pullId) },
    )

    fun autoMerge(pullId: String, method: MergeMethod?, title: String?, message: String?) = if (method == null) {
        mutation("disablePullRequestAutoMerge", buildJsonObject { put("pullRequestId", pullId) })
    } else {
        mutation(
            "enablePullRequestAutoMerge",
            buildJsonObject {
                put("pullRequestId", pullId)
                put("mergeMethod", method.graphql)
                if (!title.isNullOrBlank() && method != MergeMethod.REBASE) put("commitHeadline", title)
                if (!message.isNullOrBlank() && method != MergeMethod.REBASE) put("commitBody", message)
            },
        )
    }
}
