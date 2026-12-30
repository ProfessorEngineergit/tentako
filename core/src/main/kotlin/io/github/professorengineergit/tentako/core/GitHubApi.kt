package io.github.professorengineergit.tentako.core

import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.CacheControl
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.coroutines.executeAsync

/**
 * When we last changed what. Reads shortly after skip the 60 s http cache, and saved copies from before don't count.
 * Told apart by repository and number: reading a notification or closing one issue says nothing about the others.
 */
object Writes {
    const val WINDOW_MS = 120_000L

    private const val ALL = "*"
    private const val INBOX = "notifications"
    private val at = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val place = Regex("""(?:^|/)(?:repos|starred|subscriptions)/([^/?#]+/[^/?#]+)(?:/(?:issues|pulls)/(\d+))?""")
    /** saved GraphQL answers go by keys like "issues:meta:owner/repo#12" */
    private val inKey = Regex("""([A-Za-z0-9][A-Za-z0-9_-]*/[A-Za-z0-9._-]+)(?:#(\d+))?""")

    /** [path] of the request, null when it could have changed anything */
    fun note(path: String? = null, now: Long = System.currentTimeMillis()) {
        val clean = path?.substringBefore('?')
        val match = clean?.let(place::find)
        val scope = when {
            clean == null -> ALL
            match != null -> {
                val (repo, number) = match.destructured
                val name = repo.lowercase()
                // whatever happened to a number also shows in the repository's lists
                mark(name, now)
                if (number.isEmpty()) "$name/$ALL" else "$name#$number"
            }
            clean.trimEnd('/').endsWith("/$INBOX") || "/$INBOX/" in clean -> INBOX
            else -> ALL
        }
        mark(scope, now)
    }

    private fun mark(scope: String, now: Long) {
        at.merge(scope, now, ::maxOf)
    }

    /** the last change that may show in [what]: an address, or the key of a saved GraphQL answer */
    fun lastFor(what: String?): Long {
        val everywhere = at[ALL] ?: 0
        val match = what?.let { place.find(it.substringBefore('?')) ?: if ("://" in it || it.startsWith("/")) null else inKey.find(it) }
            // my lists and searches: anything may be in there
            ?: return at.filterKeys { it != INBOX || what?.contains(INBOX) == true }.values.maxOrNull() ?: 0
        val (repo, number) = match.destructured
        val name = repo.lowercase()
        return maxOf(everywhere, if (number.isEmpty()) at[name] ?: 0 else maxOf(at["$name/$ALL"] ?: 0, at["$name#$number"] ?: 0))
    }

    internal fun forget() = at.clear()
}

/** REST + GraphQL. Every read carries its freshness */
class GitHubApi(
    private val token: () -> String?,
    private val client: OkHttpClient,
    private val store: ResponseStore? = null,
    /** fixed base, or null to follow the active account's server ([Hosts]) */
    private val fixedApi: String? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val uploads: String = "https://uploads.github.com",
) {
    private val api: String get() = fixedApi ?: Hosts.api

    /** poll interval GitHub asks for, seconds */
    @Volatile var pollIntervalSeconds: Int = 60
        private set

    private class Page(val body: String, val receivedAt: Long, val stale: Staleness?, val headers: Headers)

    /** without is_done GitHub lists the done ones as read */
    suspend fun notifications(includeRead: Boolean, refresh: Boolean = false, maxPages: Int = 3): Loaded<List<Notification>> {
        val pages = pages("$api/notifications?all=$includeRead&is_done=false&per_page=50", refresh, maxPages, JSON)
        pages.first().headers["X-Poll-Interval"]?.toIntOrNull()?.let { pollIntervalSeconds = it }
        val base = api
        return withContext(Dispatchers.Default) {
            // a thread that moves up between two pages comes twice
            pages.merge { parseNotifications(it, base) }.let { all -> Loaded(all.value.distinctBy { it.id }, all.fetchedAt, all.stale) }
        }
    }

    suspend fun markRead(id: String) =
        send(request("$api/notifications/threads/${checkId(id)}").patch(ByteArray(0).toRequestBody()))

    /** removes the thread from the inbox, no undo on GitHub's side */
    suspend fun markDone(id: String) = send(request("$api/notifications/threads/${checkId(id)}").delete())

    /** the first hundred comments and the newest 900, [whole] up to 10,000 */
    suspend fun thread(repository: String, number: Int, refresh: Boolean = false, whole: Boolean = false): Loaded<Thread> {
        require(GitHubLinks.isRepository(repository)) { "Not a repository: $repository" }
        val base = "$api/repos/$repository/issues/$number"
        // both at once, waiting for the count first costs a whole round trip
        val (issuePage, commentPages) = coroutineScope {
            val comments = async { pages("$base/comments?per_page=100", refresh, if (whole) 100 else 10, FULL, newest = true) }
            get(base, refresh, FULL) to comments.await()
        }
        return withContext(Dispatchers.Default) { thread(repository, number, issuePage, commentPages) }
    }

    private fun thread(repository: String, number: Int, issuePage: Page, commentPages: List<Page>): Loaded<Thread> {
        val issue = json.decodeFromString<IssueDto>(issuePage.body)
        val byPage = commentPages.map { json.decodeFromString<List<CommentDto>>(it.body) }
        // someone deleting one meanwhile moves a comment to the page before
        val comments = byPage.flatten().distinctBy { it.id }
        val missing = 1 + (numberedPages(commentPages.first().headers["Link"], Int.MAX_VALUE)?.size ?: 0) - commentPages.size
        val all = listOf(issuePage) + commentPages
        val thread = Thread(
            repository = repository,
            number = number,
            title = issue.title,
            state = issue.itemState(),
            isPullRequest = issue.pullRequest != null,
            author = issue.user?.login ?: "ghost",
            body = Images.proxied(issue.body.orEmpty(), issue.bodyHtml),
            raw = issue.body,
            createdAt = millis(issue.createdAt),
            labels = issue.labels.map { Label(it.name, it.color) },
            comments = comments.map {
                val created = millis(it.createdAt)
                Comment(
                    it.user?.login ?: "ghost", Images.proxied(it.body.orEmpty(), it.bodyHtml), created, it.id,
                    // ignore the small gap of the same save
                    edited = it.updatedAt?.let { u -> millis(u) - created > 60_000 } == true,
                    association = it.authorAssociation, url = it.htmlUrl, raw = it.body,
                )
            },
            webUrl = issue.htmlUrl,
            locked = issue.locked,
            authorAssociation = issue.authorAssociation,
            leftOut = byPage.first().lastOrNull()?.takeIf { missing > 0 }?.let { LeftOut(it.id, missing * 100) },
        )
        return Loaded(thread, all.minOf { it.receivedAt }, all.firstNotNullOfOrNull { it.stale })
    }

    /** newest first, [SEARCH_PAGE] at a time */
    suspend fun search(query: String, refresh: Boolean = false, page: Int = 1): Loaded<List<WorkItem>> {
        val url = "$api/search/issues".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("sort", "updated")
            .addQueryParameter("per_page", "$SEARCH_PAGE")
            // without it GitHub refuses brackets and OR
            .apply { if (" OR " in query) addQueryParameter("advanced_search", "true") }
            .apply { if (page > 1) addQueryParameter("page", "$page") }
            .build().toString()
        val answer = get(url, refresh, JSON)
        val items = json.decodeFromString<SearchDto>(answer.body).items.map { dto ->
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
                bot = dto.user?.type == "Bot",
            )
        }
        return Loaded(items, answer.receivedAt, answer.stale)
    }

    /** via latest_comment_url. Null if it points at the issue itself or has no body */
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
            .post(Once(payload.toRequestBody(JSON_MEDIA))).build()
        return client.newCall(request).executeAsync().use { response ->
            val text = withContext(Dispatchers.IO) { response.body.string() }
            if (!response.isSuccessful) throw failure(response, text)
            Writes.note("/repos/$repository/issues/$number")
            val dto = json.decodeFromString<CommentDto>(text)
            Comment(dto.user?.login ?: "ghost", dto.body.orEmpty(), millis(dto.createdAt), dto.id)
        }
    }

    /** own comments since [since], as written, without the image addresses [thread] puts in */
    suspend fun ownComments(repository: String, number: Int, since: Long): List<String> {
        require(GitHubLinks.isRepository(repository)) { "Not a repository: $repository" }
        val me = viewer()
        val all = pages("$api/repos/$repository/issues/$number/comments?per_page=100&since=${Instant.ofEpochMilli(since)}", refresh = true, maxPages = 10, JSON)
        // a saved copy can't tell
        if (all.any { it.stale != null }) throw OfflineException()
        return all.flatMap { json.decodeFromString<List<CommentDto>>(it.body) }
            // since is about edits, too
            .filter { it.user?.login == me && millis(it.createdAt) >= since }.map { it.body.orEmpty() }
    }

    /** [notPlanned] is issues only */
    suspend fun setState(repository: String, number: Int, open: Boolean, isPullRequest: Boolean, notPlanned: Boolean = false) {
        require(GitHubLinks.isRepository(repository)) { "Not a repository: $repository" }
        val payload = buildJsonObject {
            put("state", if (open) "open" else "closed")
            if (!isPullRequest) put("state_reason", if (open) "reopened" else if (notPlanned) "not_planned" else "completed")
        }.toString()
        send(request("$api/repos/$repository/issues/$number").patch(payload.toRequestBody(JSON_MEDIA)))
    }

    suspend fun viewer(): String = json.decodeFromString<UserDto>(get("$api/user", false, JSON).body).login

    /** null = signed-in user */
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

    // generic access for features. Paths relative to the API ("/repos/o/r/pulls"),
    // same caching/offline/rate limit handling as everything else

    suspend fun <T> read(path: String, refresh: Boolean = false, accept: String = JSON, parse: (String) -> T): Loaded<T> {
        val page = get(url(path), refresh, accept)
        return Loaded(withContext(Dispatchers.Default) { parse(page.body) }, page.receivedAt, page.stale)
    }

    /** follows the Link header */
    suspend fun <T> readAll(path: String, refresh: Boolean = false, maxPages: Int = 5, accept: String = JSON, parse: (String) -> List<T>): Loaded<List<T>> {
        val pages = pages(url(path), refresh, maxPages, accept)
        return withContext(Dispatchers.Default) { pages.merge(parse) }
    }

    /** may return empty. Throws [GitHubException] when refused */
    suspend fun write(method: String, path: String, body: String? = null, accept: String = JSON): String {
        require(method in setOf("POST", "PATCH", "PUT", "DELETE")) { "Not a write: $method" }
        val payload = (body ?: if (method == "DELETE") null else "{}")?.toRequestBody(JSON_MEDIA)?.let(::Once)
        val request = request(url(path)).header("Accept", accept).method(method, payload).build()
        return client.newCall(request).executeAsync().use { response ->
            val text = withContext(Dispatchers.IO) { response.body.string() }
            if (!response.isSuccessful) throw failure(response, text)
            // GraphQL returns 200 even for failed mutations, errors are in the body
            if (request.url.encodedPath.endsWith("/graphql")) {
                val errors = runCatching { json.decodeFromString<GraphQlErrors>(text).errors }.getOrNull()
                if (!errors.isNullOrEmpty()) throw GitHubException(422, errors.first().message)
            }
            Writes.note(path.takeIf { it != "/graphql" })
            text
        }
    }

    /** a picture or video for a text, answers with its address. Only github.com has this, and only for repositories one may write to */
    suspend fun attach(repositoryId: Long, name: String, type: String, file: java.io.File): String {
        check(fixedApi != null || !Hosts.enterprise) { "Not on this server" }
        val url = "$uploads/user-attachments/assets".toHttpUrl().newBuilder()
            .addQueryParameter("name", name).addQueryParameter("content_type", type).addQueryParameter("repository_id", "$repositoryId").build()
        val request = request(url.toString()).header("Accept", JSON).post(Once(file.asRequestBody("application/octet-stream".toMediaType()))).build()
        return client.newCall(request).executeAsync().use { response ->
            val text = withContext(Dispatchers.IO) { response.body.string() }
            if (!response.isSuccessful) throw failure(response, text)
            json.decodeFromString<AttachmentDto>(text).url
        }
    }

    /**
     * last answer kept under [key], served offline or when rate limited. null = not kept.
     * [partial]: take what came back even if some items were refused, e.g. by one organization
     */
    suspend fun query(query: String, variables: JsonObject = buildJsonObject {}, key: String?, partial: Boolean = false): Loaded<String> {
        val page = graphql(query, variables, key, partial)
        return Loaded(page.body, page.receivedAt, page.stale)
    }

    /** API paths only, a crafted path must never send the token elsewhere */
    private fun url(path: String): String {
        if (path == "/graphql") return Hosts.graphqlFor(api)
        val absolute = if (path.startsWith("$api/")) path else {
            require(path.startsWith("/") && !path.startsWith("//")) { "Not an API path: $path" }
            api + path
        }
        val decoded = java.net.URLDecoder.decode(absolute.substringBefore('?').replace("+", "%2B"), "UTF-8")
        require(!decoded.split('/').any { it == ".." || it == "." }) { "Not an API path: $path" }
        return absolute
    }

    private suspend fun graphql(query: String, variables: JsonObject, key: String?, partial: Boolean = false): Page {
        if (token().isNullOrBlank()) throw GitHubException(401, "Sign in to use this")
        currentCoroutineContext()[SavedOnly]?.let { only ->
            val saved = key?.let { withContext(Dispatchers.IO) { store?.get(it) } } ?: throw only.miss()
            only.used(saved.savedAt, Writes.lastFor(key))
            return Page(saved.body, saved.savedAt, null, Headers.headersOf())
        }
        val payload = buildJsonObject {
            put("query", query)
            put("variables", variables)
        }.toString()
        return try {
            val request = request(Hosts.graphqlFor(api)).post(payload.toRequestBody(JSON_MEDIA)).build()
            client.newCall(request).executeAsync().use { response ->
                val body = withContext(Dispatchers.IO) { response.body.string() }
                if (!response.isSuccessful) throw failure(response, body)
                val errors = withContext(Dispatchers.Default) { json.decodeFromString<GraphQlErrors>(body).errors }
                if (!errors.isNullOrEmpty() && !(partial && hasData(body))) {
                    val notFound = errors.any { it.type == "NOT_FOUND" }
                    throw GitHubException(if (notFound) 404 else 422, errors.first().message)
                }
                if (key != null) withContext(Dispatchers.IO) { store?.put(key, body) }
                Page(body, clock(), null, response.headers)
            }
        } catch (e: IOException) {
            val why = when (e) {
                is RateLimitException -> Staleness.RATE_LIMITED
                is OfflineException -> Staleness.OFFLINE
                else -> throw e
            }
            val saved = key?.let { withContext(Dispatchers.IO) { store?.get(it) } } ?: throw e
            Page(saved.body, saved.savedAt, why, Headers.headersOf())
        }
    }

    private fun hasData(body: String): Boolean =
        runCatching { (json.parseToJsonElement(body) as JsonObject)["data"] is JsonObject }.getOrDefault(false)

    private fun request(url: String): Request.Builder {
        val builder = Request.Builder().url(url).header("User-Agent", "Tentako")
            .header("X-GitHub-Api-Version", "2022-11-28")
        token()?.takeIf { it.isNotBlank() }?.let { builder.header("Authorization", "Bearer $it") }
        return builder
    }

    private suspend fun get(url: String, refresh: Boolean, accept: String): Page {
        val builder = request(url).header("Accept", accept)
        val saved = currentCoroutineContext()[SavedOnly]
        if (saved != null) builder.cacheControl(Http.SAVED)
        // still sends the ETag, an unchanged answer costs no rate limit
        else if (refresh || clock() - Writes.lastFor(url) < Writes.WINDOW_MS) builder.cacheControl(REVALIDATE)
        return client.newCall(builder.build()).executeAsync().use { response ->
            val body = withContext(Dispatchers.IO) { response.body.string() }
            if (saved != null && response.code == 504) throw saved.miss()
            if (!response.isSuccessful) throw failure(response, body)
            saved?.used(response.receivedResponseAtMillis, Writes.lastFor(url))
            val stale = response.header(Http.STALE_HEADER)?.let(Staleness::valueOf)
            Page(body, response.receivedResponseAtMillis, stale, response.headers)
        }
    }

    /** [newest]: when there are too many, leave out the middle instead of the end */
    private suspend fun pages(first: String, refresh: Boolean, maxPages: Int, accept: String, newest: Boolean = false): List<Page> {
        val start = get(first, refresh, accept)
        // numbered pages: the last one is known, get the rest at once
        val rest = numberedPages(start.headers["Link"], if (newest) Int.MAX_VALUE else maxPages)?.takeLast(maxPages - 1)
        if (rest != null) return coroutineScope { listOf(start) + rest.map { async { get(it, refresh, accept) } }.awaitAll() }
        val out = mutableListOf(start)
        var url: String? = nextLink(start.headers["Link"])
        while (url != null && out.size < maxPages) {
            val page = get(url, refresh, accept)
            out += page
            url = nextLink(page.headers["Link"])
        }
        return out
    }

    private suspend fun send(builder: Request.Builder) {
        val request = builder.header("Accept", JSON).build()
        client.newCall(request).executeAsync().use { response ->
            // 304: it was like that already
            if (!response.isSuccessful && response.code != 304) throw failure(response, withContext(Dispatchers.IO) { response.body.string() })
            Writes.note(request.url.encodedPath)
        }
    }

    private fun <T> List<Page>.merge(parse: (String) -> List<T>): Loaded<List<T>> =
        Loaded(flatMap { parse(it.body) }, minOf { it.receivedAt }, firstNotNullOfOrNull { it.stale })

    private fun failure(response: Response, body: String): GitHubException {
        return GitHubException(response.code, refusal(body) ?: "GitHub answered ${response.code}")
    }

    companion object {
        const val JSON = "application/vnd.github+json"
        /** includes rendered HTML (has the image proxy URLs) */
        const val FULL = "application/vnd.github.full+json"
        const val RAW = "application/vnd.github.raw+json"
        const val DIFF = "application/vnd.github.diff"
        const val SEARCH_PAGE = 50

        val decoder = Json { ignoreUnknownKeys = true; coerceInputValues = true }

        /** "Validation Failed" alone helps nobody, the reasons are in `errors`: texts, or a message, or field and code */
        internal fun refusal(body: String): String? {
            val answer = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
            fun JsonElement?.text() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
            val message = answer["message"].text()
            val errors = answer["errors"]
            val reasons = when (errors) {
                is JsonArray -> errors.mapNotNull { e ->
                    if (e is JsonObject) e["message"].text() ?: listOfNotNull(e["field"].text(), e["code"].text()?.replace('_', ' ')).joinToString(" ").ifEmpty { null }
                    else e.text()
                }
                else -> listOfNotNull(errors.text())
            }.distinct().filter { it != message }.take(3)
            if (reasons.isEmpty()) return message
            val why = reasons.joinToString("; ")
            return if (message == null || message.startsWith("Validation Failed")) why else "$message ($why)"
        }

        /** ISO 8601 -> epoch ms */
        fun time(iso: String): Long = Instant.parse(iso).toEpochMilli()
        /** "no-cache" skips the cache entirely; max-age=0 makes OkHttp revalidate with the ETag */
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

        /** no run URL for CI notifications, but the title names the branch, so open that branch's runs */
        internal fun actionsUrl(base: String, title: String, endedAt: Long? = null): String {
            val branch = Regex("""for (\S+) branch$""").find(title.trim())?.groupValues?.get(1)
                ?: return "$base/actions"
            val runs = "$base/actions?query=" + java.net.URLEncoder.encode("branch:$branch", "UTF-8")
            // GitHub ignores the rest, here it finds the run itself
            val workflow = Regex("""^(.+?) workflow run\b""").find(title.trim())?.groupValues?.get(1)
            if (endedAt == null || workflow == null) return runs
            val outcome = Regex("""workflow run\b.*?\b(failed|succeeded|cancelled)\b""").find(title)?.groupValues?.get(1)
            return runs + "&workflow=" + java.net.URLEncoder.encode(workflow, "UTF-8") + "&ended=$endedAt" + (outcome?.let { "&outcome=$it" } ?: "")
        }

        internal fun nextLink(header: String?): String? = link(header, "next")

        private fun link(header: String?, rel: String): String? = header?.split(',')
            ?.map { it.trim() }
            ?.firstOrNull { it.endsWith("rel=\"$rel\"") }
            ?.substringAfter('<')?.substringBefore('>')

        /** addresses of page 2 to the last, null if the pages aren't numbered or there is only one */
        internal fun numberedPages(header: String?, maxPages: Int): List<String>? {
            val next = nextLink(header) ?: return null
            val last = link(header, "last") ?: return null
            val page = Regex("([?&]page=)(\\d+)")
            if (page.find(next)?.groupValues?.get(2) != "2") return null
            val count = page.find(last)?.groupValues?.get(2)?.toIntOrNull() ?: return null
            return (2..minOf(count, maxPages)).map { n -> page.replace(next) { it.groupValues[1] + n } }
        }

        private val commitSha = Regex("[0-9a-f]{7,64}")

        /** [api] of the account they belong to, it may not be the one on screen */
        fun parseNotifications(body: String, api: String = Hosts.api): List<Notification> =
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
                val about = dto.subject.url?.substringAfterLast('/')
                val number = about?.toIntOrNull()
                    ?.takeIf { kind == SubjectKind.ISSUE || kind == SubjectKind.PULL_REQUEST }
                val base = "${Hosts.webFor(api)}/$repository"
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
                        // took part in it
                        "comment", "state_change" -> Reason.COMMENT
                        "subscribed", "manual" -> Reason.SUBSCRIBED
                        else -> Reason.OTHER
                    },
                    unread = dto.unread,
                    updatedAt = millis(dto.updatedAt),
                    number = number,
                    latestCommentUrl = dto.subject.latestCommentUrl?.takeIf { it.startsWith("$api/") },
                    webUrl = when {
                        kind == SubjectKind.PULL_REQUEST && number != null -> "$base/pull/$number"
                        kind == SubjectKind.ISSUE && number != null -> "$base/issues/$number"
                        kind == SubjectKind.DISCUSSION && about?.toIntOrNull() != null -> "$base/discussions/$about"
                        kind == SubjectKind.COMMIT && about != null && commitSha.matches(about) -> "$base/commit/$about"
                        // on the web both show the list, the app finds the one it is about
                        kind == SubjectKind.RELEASE -> about?.toLongOrNull()?.let { "$base/releases?release=$it" } ?: "$base/releases"
                        kind == SubjectKind.DISCUSSION -> "$base/discussions?discussions_q=" + java.net.URLEncoder.encode(dto.subject.title, "UTF-8")
                        kind == SubjectKind.CHECK_SUITE -> actionsUrl(base, dto.subject.title, millis(dto.updatedAt))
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
    @Serializable private data class AttachmentDto(val url: String)
    @Serializable private data class UserDto(val login: String, val type: String? = null)
    @Serializable private data class LabelDto(val name: String, val color: String = "888888")
    @Serializable private data class PullRequestRef(@SerialName("merged_at") val mergedAt: String? = null)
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
        val locked: Boolean = false,
        @SerialName("author_association") val authorAssociation: String = "NONE",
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
        @SerialName("updated_at") val updatedAt: String? = null,
        @SerialName("author_association") val authorAssociation: String = "NONE",
        @SerialName("html_url") val htmlUrl: String = "",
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

/** okhttp quietly repeats a request when a connection breaks, a write must not go out twice */
private class Once(private val body: RequestBody) : RequestBody() {
    override fun contentType() = body.contentType()
    override fun contentLength() = body.contentLength()
    override fun writeTo(sink: okio.BufferedSink) = body.writeTo(sink)
    override fun isOneShot() = true
}

private fun itemState(state: String, reason: String?, draft: Boolean, isPull: Boolean, mergedAt: String?): ItemState = when {
    state == "open" && draft -> ItemState.DRAFT
    state == "open" -> ItemState.OPEN
    isPull && mergedAt != null -> ItemState.MERGED
    state == "closed" && (reason == "not_planned" || reason == "duplicate") -> ItemState.NOT_PLANNED
    state == "closed" -> ItemState.CLOSED
    else -> ItemState.UNKNOWN
}
