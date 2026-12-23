package io.github.professorengineergit.tentako.features.pulls

import io.github.professorengineergit.tentako.core.CheckState
import io.github.professorengineergit.tentako.core.Hosts
/** demo mode, never talks to GitHub */
object PullsDemo {
    private const val HOUR = 3_600_000L
    private fun ago(hours: Double) = System.currentTimeMillis() - (hours * HOUR).toLong()

    const val HEAD = "3f9a2c1d7e4b5a6c8d9e0f1a2b3c4d5e6f7a8b9c"
    private const val BASE = "a1b2c3d4e5f60718293a4b5c6d7e8f9012345678"

    fun pull(repository: String, number: Int) = PullInfo(
        number = number, title = if (number == 57) "Bump coil to 3.7.0" else "Render SVG images in markdown",
        open = true, draft = number == 61, merged = false, mergeable = true,
        mergeableState = if (number == 61) "draft" else "blocked",
        headRef = "svg-images", headSha = HEAD, headRepo = repository, headLabel = "coral:svg-images",
        baseRef = "main", baseSha = BASE, baseRepo = repository, author = "coral", nodeId = "PR_demo$number",
        commits = commits().size, additions = files().sumOf { it.additions }, deletions = files().sumOf { it.deletions },
        changedFiles = files().size, requestedReviewers = listOf("kelp"), requestedTeams = listOf("rendering"),
        autoMerge = false, htmlUrl = "${Hosts.web}/$repository/pull/$number",
    )

    fun repo(repository: String) = RepoInfo(
        repository, allowMerge = true, allowSquash = true, allowRebase = false, allowAutoMerge = true,
        deleteBranchOnMerge = false, canPush = true, defaultBranch = "main",
        parent = "example/ink".takeIf { repository.startsWith("you/") }, parentBranch = "main",
    )

    fun reviews() = listOf(
        ReviewInfo(1, "drift", ReviewState.COMMENTED, ago(20.0), "A few small things."),
        ReviewInfo(2, "reef", ReviewState.CHANGES_REQUESTED, ago(6.0), "Please handle SVGs without a size."),
        ReviewInfo(3, "drift", ReviewState.APPROVED, ago(2.0), ""),
    )

    fun checks() = listOf(
        CheckItem("build", CheckState.SUCCESS, "success", ago(1.2), ago(1.1), "${Hosts.web}/example/ink/actions/runs/1001/job/1", "GitHub Actions"),
        CheckItem("unit tests", CheckState.SUCCESS, "success", ago(1.2), ago(1.05), "${Hosts.web}/example/ink/actions/runs/1001/job/2", "GitHub Actions"),
        CheckItem("lint", CheckState.FAILURE, "failure", ago(1.2), ago(1.15), "${Hosts.web}/example/ink/actions/runs/1001/job/3", "GitHub Actions"),
        CheckItem("screenshot tests", CheckState.PENDING, "in_progress", ago(0.2), null, "${Hosts.web}/example/ink/actions/runs/1002", "GitHub Actions"),
        CheckItem("coverage", CheckState.SUCCESS, "Coverage 84% (+0.6%)", ago(1.0), ago(0.9), "https://example.com/coverage/ink/42", null),
    )

    fun commits() = listOf(
        CommitInfo("9c1e5b7a3d2f4e6a8b0c1d2e3f4a5b6c7d8e9f01", "Add an SVG decoder for images in markdown", "Coral", "coral", ago(30.0), CheckState.SUCCESS),
        CommitInfo("5d4c3b2a1f0e9d8c7b6a5f4e3d2c1b0a9f8e7d6c", "Test wide and unsized SVG images\n\nUnsized images fall back to 24 dp.", "Coral", "coral", ago(5.0), CheckState.FAILURE),
        CommitInfo(HEAD, "Use the image proxy for SVG badges", "Coral", "coral", ago(1.3), CheckState.PENDING),
    )

    fun files() = listOf(
        FileChange("app/src/main/kotlin/ink/Markdown.kt", null, FileStatus.MODIFIED, 9, 3, MARKDOWN_PATCH, "b1", "${Hosts.web}/example/ink/blob/$HEAD/app/src/main/kotlin/ink/Markdown.kt"),
        FileChange("app/src/main/kotlin/ink/SvgImages.kt", null, FileStatus.ADDED, 18, 0, SVG_PATCH, "b2", null),
        FileChange("app/src/test/kotlin/ink/SvgImagesTest.kt", null, FileStatus.ADDED, 12, 0, TEST_PATCH, "b3", null),
        FileChange("README.md", null, FileStatus.MODIFIED, 3, 3, README_PATCH, "b4", null),
        FileChange("docs/images/svg-before.png", "docs/svg-before.png", FileStatus.RENAMED, 0, 0, null, "b5", null),
        FileChange("gradle/libs.versions.toml", null, FileStatus.MODIFIED, 2, 1, GRADLE_PATCH, "b6", null),
    )

    fun comments(): List<ReviewComment> = listOf(
        comment(101, "app/src/main/kotlin/ink/Markdown.kt", 23, Side.RIGHT, "reef", "Should this use the proxy for **all** images, or only SVG?", 6.0),
        comment(102, "app/src/main/kotlin/ink/Markdown.kt", 23, Side.RIGHT, "coral", "Only SVG for now; PNGs already go through it.", 5.0, reply = 101),
        comment(103, "app/src/main/kotlin/ink/SvgImages.kt", 11, Side.RIGHT, "drift", "```suggestion\n        val size = svg.intrinsicSize ?: DEFAULT_SIZE\n```", 20.0, start = 10),
        comment(104, "app/src/main/kotlin/ink/Markdown.kt", null, Side.RIGHT, "drift", "Typo: \"imagse\".", 22.0),
    )

    fun meta() = PullMeta(
        threads = listOf(
            ThreadMeta("T_101", resolved = false, outdated = false, canResolve = true, firstCommentId = 101),
            ThreadMeta("T_103", resolved = true, outdated = false, canResolve = true, firstCommentId = 103),
            ThreadMeta("T_104", resolved = false, outdated = true, canResolve = true, firstCommentId = 104),
        ),
        viewed = mapOf("gradle/libs.versions.toml" to "VIEWED"),
    )

    fun commit(sha: String): CommitDetail {
        val info = commits().firstOrNull { it.sha.startsWith(sha) || sha.startsWith(it.sha.take(7)) } ?: commits().last()
        val files = files().take(2)
        return CommitDetail(info, BASE, files.sumOf { it.additions }, files.sumOf { it.deletions }, files, "${Hosts.web}/example/ink/commit/${info.sha}")
    }

    fun compare() = Comparison("ahead", 3, 0, commits(), files())

    fun branches() = listOf("main", "develop", "svg-images", "feature/offline-banner", "fix/large-diff-crash")

    fun labels() = listOf(LabelInfo("enhancement", "a2eeef"), LabelInfo("bug", "d73a4a"), LabelInfo("rendering", "5319e7"), LabelInfo("documentation", "0075ca"))

    fun collaborators() = listOf("coral", "drift", "reef", "kelp", "anemone")

    fun teams() = listOf("rendering", "maintainers")

    const val TEMPLATE = "## What changes\n\n\n## How to test\n\n- [ ] \n"

    private fun comment(id: Long, path: String, line: Int?, side: Side, author: String, body: String, hours: Double, reply: Long? = null, start: Int? = null) =
        ReviewComment(
            id = id, nodeId = "C_$id", path = path, line = line, originalLine = line ?: 14, startLine = start, side = side,
            startSide = start?.let { side }, body = body, author = author, createdAt = ago(hours), inReplyTo = reply,
            diffHunk = "@@ -10,6 +10,7 @@ fun MarkdownText(\n     val type = MaterialTheme.typography\n-    // imagse load from their hosts",
            htmlUrl = "${Hosts.web}/example/ink/pull/42#discussion_r$id",
        )

    private val MARKDOWN_PATCH = """
        @@ -1,8 +1,9 @@
         package ink

         import androidx.compose.runtime.Composable
        +import ink.svg.SvgImages
         import com.mikepenz.markdown.m3.Markdown

         /** GitHub-flavoured Markdown. */
         @Composable
        @@ -18,10 +19,15 @@ fun MarkdownText(markdown: String) {
             val type = MaterialTheme.typography
        -    // Images load from their hosts.
        -    val content = markdown
        +    // SVG images go through the image proxy, so they render and do not leak the IP address.
        +    val content = remember(markdown) { SvgImages.proxied(markdown) }
             Markdown(
                 content = content,
        -        imageTransformer = Coil3ImageTransformerImpl,
        +        imageTransformer = SvgImages.transformer,
        +        typography = markdownTypography(h1 = type.titleLarge),
             )
        +    if (BuildConfig.DEBUG) {
        +        SvgImages.logMissingSizes(markdown)
        +    }
         }
    """.trimIndent()

    private val SVG_PATCH = """
        @@ -0,0 +1,18 @@
        +package ink.svg
        +
        +import coil3.svg.SvgDecoder
        +
        +/** SVG images in markdown, with a size when the file has none. */
        +object SvgImages {
        +    private const val DEFAULT_SIZE = 24
        +
        +    fun proxied(markdown: String): String =
        +        markdown.replace(Regex("\\(https://img.shields.io/"), "(https://camo.example/")
        +
        +    val size = svg.intrinsicSize
        +
        +    val transformer = SvgTransformer(SvgDecoder.Factory())
        +
        +    fun logMissingSizes(markdown: String) =
        +		println("SVG without size in ${'$'}{markdown.length} chars")
        +}
        \ No newline at end of file
    """.trimIndent()

    private val TEST_PATCH = """
        @@ -0,0 +1,12 @@
        +package ink.svg
        +
        +import org.junit.Assert.assertEquals
        +import org.junit.Test
        +
        +class SvgImagesTest {
        +    @Test
        +    fun `wide images keep their width`() {
        +        val image = SvgImages.measure("<svg width='320' height='20'/>")
        +        assertEquals(320, image.width)
        +    }
        +}
    """.trimIndent()

    private val README_PATCH = """
        @@ -3,9 +3,9 @@
         Ink renders GitHub-flavoured markdown.

         ## Features
        -- Tables
        -- Task lists
        -- Images
        +-   Tables
        +-   Task lists
        +-   Images

         ## License

    """.trimIndent()

    private val GRADLE_PATCH = """
        @@ -4,7 +4,8 @@ kotlin = "2.5.0"
         compose = "2026.12.00"
        -coil = "3.6.0"
        +coil = "3.7.0"
        +coil-svg = "3.7.0"

         [libraries]
         coil-compose = { module = "io.coil-kt.coil3:coil-compose", version.ref = "coil" }
    """.trimIndent()
}
