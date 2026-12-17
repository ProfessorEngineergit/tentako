package io.github.professorengineergit.tentako.core

import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.CacheControl
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.coroutines.executeAsync

/** GitHub's REST and GraphQL API, as far as the app uses it. Every read says how fresh it is. */
class GitHubApi(
    private val token: () -> String?,
    private val client: OkHttpClient,
    private val store: ResponseStore? = null,
    private val api: String = "https://api.github.com",
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** How often GitHub wants the notifications to be asked for, in seconds. */
    @Volatile var pollIntervalSeconds: Int = 60
        private set

    private class Page(val body: String, val receivedAt: Long, val stale: Staleness?, val headers: Headers)

    suspend fun notifications(includeRead: Boolean, refresh: Boolean = false, maxPages: Int = 3): Loaded<List<Notification>> {
        val pages = pages("$api/notifications?all=$includeRead&per_page=50", refresh, maxPages, JSON)
        pages.first().headers["X-Poll-Interval"]?.toIntOrNull()?.let { pollIntervalSeconds = it }
        return pages.merge(::parseNotifications)
    }

    suspend fun markRead(id: String) =
        send(request("$api/notifications/threads/${checkId(id)}").patch(ByteArray(0).toRequestBody()))

    /** "Done" removes the thread from the inbox. GitHub has no way to undo it. */
    suspend fun markDone(id: String) = send(request("$api/notifications/threads/${checkId(id)}").delete())

    suspend fun thread(repository: String, number: Int, refresh: Boolean = false): Loaded<Thread> {
        require(GitHubLinks.isRepository(repository)) { "Not a repository: $repository" }
        val issuePage = get("$api/repos/$repository/issues/$number", refresh, FULL)
        val issue = json.decodeFromString<IssueDto>(issuePage.body)
        val commentPages = if (issue.comments == 0) emptyList()
        else pages("$api/repos/$repository/issues/$number/comments?per_page=100", refresh, 10, FULL)
        val comments = commentPages.flatMap { json.decodeFromString<List<CommentDto>>(it.body) }
        val all = listOf(issuePage) + commentPages
        val thread = Thread(
            repository = repository,
            number = number,
            title = issue.title,
            state = issue.itemState(),
            isPullRequest = issue.pullRequest != null,
            author = issue.user?.login ?: "ghost",
            body = Images.proxied(issue.body.orEmpty(), issue.bodyHtml),
            createdAt = millis(issue.createdAt),
            labels = issue.labels.map { Label(it.name, it.color) },
            comments = comments.map {
                Comment(it.user?.login ?: "ghost", Images.proxied(it.body.orEmpty(), it.bodyHtml), millis(it.createdAt), it.id)
            },
            webUrl = issue.htmlUrl,
        )
        return Loaded(thread, all.minOf { it.receivedAt }, all.firstNotNullOfOrNull { it.stale })
    }

    /** Issues and pull requests found with GitHub's search syntax, newest first. */
    suspend fun search(query: String, refresh: Boolean = false): Loaded<List<WorkItem>> {
        val url = "$api/search/issues".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("sort", "updated")
            .addQueryParameter("per_page", "50")
            .build().toString()
        val page = get(url, refresh, JSON)
        val items = json.decodeFromString<SearchDto>(page.body).items.map { dto ->
            WorkItem(
                repository = dto.repositoryUrl.substringAfter("/repos/"),
                number = dto.number,
                title = dto.title,
                state = dto.itemState(),
                isPullRequest = dto.pullRequest != null,
                author = dto.user?.login ?: "ghost",
                updatedAt = millis(dto.updatedAt),
                comments = dto.comments,
                webUrl = dto.htmlUrl,
            )
        }
        return Loaded(items, page.receivedAt, page.stale)
    }

    /**
     * The newest comment of a notification's thread, from its latest_comment_url. Null when the
     * link names the issue itself rather than a comment, or the answer has no text.
     */
    suspend fun latestComment(url: String): CommentPreview? {
        if (!url.startsWith("$api/")) return null
        val page = read(url) { body -> json.parseToJsonElement(body) as? kotlinx.serialization.json.JsonObject }.value ?: return null
        fun text(key: String) = (page[key] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
        fun login(key: String) = ((page[key] as? kotlinx.serialization.json.JsonObject)?.get("login") as? kotlinx.serialization.json.JsonPrimitive)?.content
        val author = login("user") ?: login("author") ?: return null
        val body = text("body")?.takeIf { it.isNotBlank() } ?: return null
        return CommentPreview(author, body)
    }

    suspend fun addComment(repository: String, number: Int, body: String): Comment {
        require(GitHubLinks.isRepository(repository)) { "Not a repository: $repository" }
        val payload = buildJsonObject { put("body", body) }.toString()
        val request = request("$api/repos/$repository/issues/$number/comments").header("Accept", JSON)
            .post(payload.toRequestBody(JSON_MEDIA)).build()
        return client.newCall(request).executeAsync().use { response ->
            val text = withContext(Dispatchers.IO) { response.body.string() }
            if (!response.isSuccessful) throw failure(response, text)
            val dto = json.decodeFromString<CommentDto>(text)
            Comment(dto.user?.login ?: "ghost", dto.body.orEmpty(), millis(dto.createdAt), dto.id)
        }
    }

    /** Closes or reopens. [notPlanned] only applies to issues. */
    suspend fun setState(repository: String, number: Int, open: Boolean, isPullRequest: Boolean, notPlanned: Boolean = false) {
        require(GitHubLinks.isRepository(repository)) { "Not a repository: $repository" }
        val payload = buildJsonObject {
            put("state", if (open) "open" else "closed")
            if (!isPullRequest) put("state_reason", if (open) "reopened" else if (notPlanned) "not_planned" else "completed")
        }.toString()
        send(request("$api/repos/$repository/issues/$number").patch(payload.toRequestBody(JSON_MEDIA)))
    }

    /** The signed-in user's login. */
    suspend fun viewer(): String = json.decodeFromString<UserDto>(get("$api/user", false, JSON).body).login

    /** The contribution calendar of [login], or of the signed-in user when it is null. */
    suspend fun contributions(login: String?): Loaded<ContributionCalendar> {
        if (login != null) require(GitHubLinks.isLogin(login)) { "Not a user name: $login" }
        val page = if (login == null) graphql("query { viewer { ...C } } $CALENDAR", buildJsonObject {}, "contributions:@me")
        else graphql("query(\$login: String!) { user(login: \$login) { ...C } } $CALENDAR", buildJsonObject { put("login", login) }, "contributions:$login")
        val data = json.decodeFromString<ContributionsResponse>(page.body).data
        val user = data?.viewer ?: data?.user ?: throw GitHubException(404, "User not found: $login")
        val calendar = user.contributionsCollection.contributionCalendar
        val weeks = calendar.weeks.map { week ->
            week.contributionDays.map { ContributionDay(it.date, it.contributionCount, level(it.contributionLevel)) }
        }
        return Loaded(ContributionCalendar(user.login, calendar.totalContributions, weeks), page.receivedAt, page.stale)
    }

    // General access for feature code. Paths are relative to the API ("/repos/o/r/pulls"); the
    // same caching, offline copies and rate limit handling apply as everywhere else.

    /** One GET, decoded with [parse]. */
    suspend fun <T> read(path: String, refresh: Boolean = false, accept: String = JSON, parse: (String) -> T): Loaded<T> {
        val page = get(url(path), refresh, accept)
        return Loaded(parse(page.body), page.receivedAt, page.stale)
    }

    /** A paged GET (following the Link header), each page decoded with [parse]. */
    suspend fun <T> readAll(path: String, refresh: Boolean = false, maxPages: Int = 5, accept: String = JSON, parse: (String) -> List<T>): Loaded<List<T>> =
        pages(url(path), refresh, maxPages, accept).merge(parse)

    /** Changes something. Returns GitHub's answer (may be empty). Throws [GitHubException] when refused. */
    suspend fun write(method: String, path: String, body: String? = null, accept: String = JSON): String {
        require(method in setOf("POST", "PATCH", "PUT", "DELETE")) { "Not a write: $method" }
        val payload = (body ?: if (method == "DELETE") null else "{}")?.toRequestBody(JSON_MEDIA)
        val request = request(url(path)).header("Accept", accept).method(method, payload).build()
        return client.newCall(request).executeAsync().use { response ->
            val text = withContext(Dispatchers.IO) { response.body.string() }
            if (!response.isSuccessful) throw failure(response, text)
            // GraphQL answers 200 even when a mutation fails; the errors are in the body.
            if (request.url.encodedPath.endsWith("/graphql")) {
                val errors = runCatching { json.decodeFromString<GraphQlErrors>(text).errors }.getOrNull()
                if (!errors.isNullOrEmpty()) throw GitHubException(422, errors.first().message)
            }
            text
        }
    }

    /** A GraphQL query; the last answer is kept under [key] and served when offline or limited. */
    suspend fun query(query: String, variables: JsonObject = buildJsonObject {}, key: String): Loaded<String> {
        val page = graphql(query, variables, key)
        return Loaded(page.body, page.receivedAt, page.stale)
    }

    /** Only API paths: a crafted path must never send the token somewhere else. */
    private fun url(path: String): String {
        val absolute = if (path.startsWith("$api/")) path else {
            require(path.startsWith("/") && !path.startsWith("//")) { "Not an API path: $path" }
            api + path
        }
        val decoded = java.net.URLDecoder.decode(absolute.substringBefore('?').replace("+", "%2B"), "UTF-8")
        require(!decoded.split('/').any { it == ".." || it == "." }) { "Not an API path: $path" }
        return absolute
    }

    private suspend fun graphql(query: String, variables: JsonObject, key: String): Page {
        if (token().isNullOrBlank()) throw GitHubException(401, "Sign in to use this")
        val payload = buildJsonObject {
            put("query", query)
            put("variables", variables)
        }.toString()
        return try {
            val request = request("$api/graphql").post(payload.toRequestBody(JSON_MEDIA)).build()
            client.newCall(request).executeAsync().use { response ->
                val body = withContext(Dispatchers.IO) { response.body.string() }
                if (!response.isSuccessful) throw failure(response, body)
                val errors = json.decodeFromString<GraphQlErrors>(body).errors
                if (!errors.isNullOrEmpty()) {
                    val notFound = errors.any { it.type == "NOT_FOUND" }
                    throw GitHubException(if (notFound) 404 else 422, errors.first().message)
                }
                store?.put(key, body)
                Page(body, clock(), null, response.headers)
            }
        } catch (e: IOException) {
            val why = when (e) {
                is RateLimitException -> Staleness.RATE_LIMITED
                is OfflineException -> Staleness.OFFLINE
                else -> throw e
            }
            val saved = store?.get(key) ?: throw e
            Page(saved.body, saved.savedAt, why, Headers.headersOf())
        }
    }

    private fun request(url: String): Request.Builder {
        val builder = Request.Builder().url(url).header("User-Agent", "Tentako")
            .header("X-GitHub-Api-Version", "2022-11-28")
        token()?.takeIf { it.isNotBlank() }?.let { builder.header("Authorization", "Bearer $it") }
        return builder
    }

    private suspend fun get(url: String, refresh: Boolean, accept: String): Page {
        val builder = request(url).header("Accept", accept)
        // "Ask again" still sends the ETag, so an unchanged answer costs no rate limit.
        if (refresh) builder.cacheControl(REVALIDATE)
        return client.newCall(builder.build()).executeAsync().use { response ->
            val body = withContext(Dispatchers.IO) { response.body.string() }
            if (!response.isSuccessful) throw failure(response, body)
            val stale = response.header(Http.STALE_HEADER)?.let(Staleness::valueOf)
            Page(body, response.receivedResponseAtMillis, stale, response.headers)
        }
    }

    private suspend fun pages(first: String, refresh: Boolean, maxPages: Int, accept: String): List<Page> {
        val out = mutableListOf<Page>()
        var url: String? = first
        while (url != null && out.size < maxPages) {
            val page = get(url, refresh, accept)
            out += page
            url = nextLink(page.headers["Link"])
        }
        return out
    }

    private suspend fun send(builder: Request.Builder) {
        client.newCall(builder.header("Accept", JSON).build()).executeAsync().use { response ->
            if (!response.isSuccessful) throw failure(response, withContext(Dispatchers.IO) { response.body.string() })
        }
    }

    private fun <T> List<Page>.merge(parse: (String) -> List<T>): Loaded<List<T>> =
        Loaded(flatMap { parse(it.body) }, minOf { it.receivedAt }, firstNotNullOfOrNull { it.stale })

    private fun failure(response: Response, body: String): GitHubException {
        val message = runCatching { json.decodeFromString<MessageDto>(body).message }.getOrNull()
        return GitHubException(response.code, message ?: "GitHub answered ${response.code}")
    }

    companion object {
        const val JSON = "application/vnd.github+json"
        /** Also returns the rendered HTML, which holds GitHub's image proxy addresses. */
        const val FULL = "application/vnd.github.full+json"
        /** File contents as they are. */
        const val RAW = "application/vnd.github.raw+json"
        /** A pull request or commit as a unified diff. */
        const val DIFF = "application/vnd.github.diff"

        /** Lenient decoder for GitHub's JSON, for feature code. */
        val decoder = Json { ignoreUnknownKeys = true; coerceInputValues = true }

        /** GitHub's ISO 8601 times as epoch milliseconds. */
        fun time(iso: String): Long = Instant.parse(iso).toEpochMilli()
        /** "no-cache" would skip the cache entirely; max-age=0 makes OkHttp ask with the ETag. */
        private val REVALIDATE = CacheControl.Builder().maxAge(0, java.util.concurrent.TimeUnit.SECONDS).build()
        private val JSON_MEDIA = "application/json".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }

        private const val CALENDAR = "fragment C on User { login contributionsCollection { contributionCalendar " +
            "{ totalContributions weeks { contributionDays { date contributionCount contributionLevel } } } } }"

        private fun checkId(id: String) = id.also { require(it.isNotEmpty() && it.all(Char::isDigit)) { "Bad thread id" } }

        private fun millis(iso: String) = Instant.parse(iso).toEpochMilli()

        private fun level(name: String) = when (name) {
            "FIRST_QUARTILE" -> 1
            "SECOND_QUARTILE" -> 2
            "THIRD_QUARTILE" -> 3
            "FOURTH_QUARTILE" -> 4
            else -> 0
        }

        /**
         * GitHub gives no run address for CI notifications. The title ("CI workflow run failed for
         * main branch") names the branch, so at least the runs of that branch open.
         */
        internal fun actionsUrl(base: String, title: String): String {
            val branch = Regex("""for (\S+) branch$""").find(title.trim())?.groupValues?.get(1)
                ?: return "$base/actions"
            return "$base/actions?query=" + java.net.URLEncoder.encode("branch:$branch", "UTF-8")
        }

        internal fun nextLink(header: String?): String? = header?.split(',')
            ?.map { it.trim() }
            ?.firstOrNull { it.endsWith("rel=\"next\"") }
            ?.substringAfter('<')?.substringBefore('>')

        fun parseNotifications(body: String): List<Notification> =
            json.decodeFromString<List<NotificationDto>>(body).map { dto ->
                val repository = dto.repository.fullName
                val kind = when (dto.subject.type) {
                    "Issue" -> SubjectKind.ISSUE
                    "PullRequest" -> SubjectKind.PULL_REQUEST
                    "Discussion" -> SubjectKind.DISCUSSION
                    "Release" -> SubjectKind.RELEASE
                    "Commit" -> SubjectKind.COMMIT
                    "CheckSuite" -> SubjectKind.CHECK_SUITE
                    else -> SubjectKind.OTHER
                }
                val number = dto.subject.url?.substringAfterLast('/')?.toIntOrNull()
                    ?.takeIf { kind == SubjectKind.ISSUE || kind == SubjectKind.PULL_REQUEST }
                val base = "https://github.com/$repository"
                Notification(
                    id = dto.id,
                    repository = repository,
                    title = dto.subject.title,
                    kind = kind,
                    reason = when (dto.reason) {
                        "review_requested" -> Reason.REVIEW_REQUESTED
                        "mention", "team_mention" -> Reason.MENTION
                        "assign" -> Reason.ASSIGN
                        "author" -> Reason.AUTHOR
                        "ci_activity" -> Reason.CI
                        "subscribed", "manual", "comment", "state_change" -> Reason.SUBSCRIBED
                        else -> Reason.OTHER
                    },
                    unread = dto.unread,
                    updatedAt = millis(dto.updatedAt),
                    number = number,
                    latestCommentUrl = dto.subject.latestCommentUrl?.takeIf { it.startsWith("https://api.github.com/") },
                    webUrl = when {
                        kind == SubjectKind.PULL_REQUEST && number != null -> "$base/pull/$number"
                        kind == SubjectKind.ISSUE && number != null -> "$base/issues/$number"
                        kind == SubjectKind.RELEASE -> "$base/releases"
                        kind == SubjectKind.DISCUSSION -> "$base/discussions"
                        kind == SubjectKind.CHECK_SUITE -> actionsUrl(base, dto.subject.title)
                        else -> base
                    },
                )
            }
    }

    @Serializable private data class NotificationDto(
        val id: String,
        val unread: Boolean,
        val reason: String,
        @SerialName("updated_at") val updatedAt: String,
        val subject: SubjectDto,
        val repository: RepositoryDto,
    )

    @Serializable private data class SubjectDto(
        val title: String,
        val type: String,
        val url: String? = null,
        @SerialName("latest_comment_url") val latestCommentUrl: String? = null,
    )
    @Serializable private data class RepositoryDto(@SerialName("full_name") val fullName: String)
    @Serializable private data class UserDto(val login: String)
    @Serializable private data class LabelDto(val name: String, val color: String = "888888")
    @Serializable private data class PullRequestRef(@SerialName("merged_at") val mergedAt: String? = null)
    @Serializable private data class MessageDto(val message: String? = null)

    @Serializable private data class IssueDto(
        val title: String,
        val state: String,
        @SerialName("state_reason") val stateReason: String? = null,
        val draft: Boolean = false,
        @SerialName("pull_request") val pullRequest: PullRequestRef? = null,
        val body: String? = null,
        @SerialName("body_html") val bodyHtml: String? = null,
        val user: UserDto? = null,
        val labels: List<LabelDto> = emptyList(),
        val comments: Int = 0,
        @SerialName("created_at") val createdAt: String,
        @SerialName("html_url") val htmlUrl: String,
    ) {
        fun itemState() = itemState(state, stateReason, draft, pullRequest != null, pullRequest?.mergedAt)
    }

    @Serializable private data class SearchItemDto(
        val number: Int,
        val title: String,
        val state: String,
        @SerialName("state_reason") val stateReason: String? = null,
        val draft: Boolean = false,
        @SerialName("pull_request") val pullRequest: PullRequestRef? = null,
        val user: UserDto? = null,
        val comments: Int = 0,
        @SerialName("repository_url") val repositoryUrl: String,
        @SerialName("updated_at") val updatedAt: String,
        @SerialName("html_url") val htmlUrl: String,
    ) {
        fun itemState() = itemState(state, stateReason, draft, pullRequest != null, pullRequest?.mergedAt)
    }

    @Serializable private data class SearchDto(val items: List<SearchItemDto>)

    @Serializable private data class CommentDto(
        val id: Long = 0,
        val body: String? = null,
        @SerialName("body_html") val bodyHtml: String? = null,
        val user: UserDto? = null,
        @SerialName("created_at") val createdAt: String,
    )

    @Serializable private data class GraphQlError(val message: String, val type: String? = null)
    @Serializable private data class GraphQlErrors(val errors: List<GraphQlError>? = null)
    @Serializable private data class ContributionsResponse(val data: ContributionsData? = null)
    @Serializable private data class ContributionsData(val user: CalendarUser? = null, val viewer: CalendarUser? = null)
    @Serializable private data class CalendarUser(val login: String, val contributionsCollection: CollectionDto)
    @Serializable private data class CollectionDto(val contributionCalendar: CalendarDto)
    @Serializable private data class CalendarDto(val totalContributions: Int, val weeks: List<WeekDto>)
    @Serializable private data class WeekDto(val contributionDays: List<DayDto>)
    @Serializable private data class DayDto(val date: String, val contributionCount: Int, val contributionLevel: String)
}

private fun itemState(state: String, reason: String?, draft: Boolean, isPull: Boolean, mergedAt: String?): ItemState = when {
    state == "open" && draft -> ItemState.DRAFT
    state == "open" -> ItemState.OPEN
    isPull && mergedAt != null -> ItemState.MERGED
    state == "closed" && reason == "not_planned" -> ItemState.NOT_PLANNED
    state == "closed" -> ItemState.CLOSED
    else -> ItemState.UNKNOWN
}
