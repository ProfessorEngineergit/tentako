package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.WorkItem

/** demo mode only, never talks to GitHub */
object ReposDemo {
    private const val HOUR = 3_600_000L
    private fun ago(hours: Int) = System.currentTimeMillis() - hours * HOUR

    /** in memory only */
    val starred by lazy { (repos.filter { it.stars > 1000 }.map { it.fullName } + "example/ink").toMutableSet() }
    fun starredNames(): Set<String> = starred.toSet()
    val watching = mutableMapOf<String, WatchState>()
    val extraBranches = mutableMapOf<String, MutableList<Branch>>()
    val deletedBranches = mutableSetOf<String>()

    private fun summary(name: String, description: String, language: String, stars: Int, forks: Int, hours: Int) =
        RepoSummary(name, description, language, stars, forks, ago(hours))

    val repos = listOf(
        summary("example/ink", "Markdown rendering for Compose, with SVG, tables and task lists.", "Kotlin", 1_284, 96, 2),
        summary("example/reef", "A calm, keyboard-first notes app.", "TypeScript", 342, 21, 20),
        summary("example/kelp", "Tiny HTTP toolkit with offline caching.", "Rust", 2_051, 133, 70),
        summary("coral/dotfiles", "My shell, editor and terminal setup.", "Shell", 12, 1, 200),
        summary("drift/tide-charts", "Tide predictions as SVG charts.", "Python", 77, 9, 400),
    )

    fun repo(fullName: String): Repo {
        val s = repos.firstOrNull { it.fullName == fullName } ?: summary(fullName, "A demo repository.", "Kotlin", 5, 0, 30)
        return Repo(
            fullName = s.fullName, owner = s.fullName.substringBefore('/'), ownerAvatar = null, description = s.description,
            homepage = "https://example.com", topics = listOf("android", "markdown", "compose"), license = "Apache-2.0",
            stars = s.stars, forks = s.forks, watchers = 18, openIssues = 23,
            defaultBranch = "main", language = s.language, isPrivate = false, isFork = false, parent = null, archived = false,
            hasIssues = true, hasWiki = true, hasDiscussions = true, canPush = s.fullName.startsWith("example/"),
            isAdmin = s.fullName.startsWith("example/"), pushedAt = s.updatedAt,
        )
    }

    fun settingsJson(fullName: String): kotlinx.serialization.json.JsonObject {
        val r = repo(fullName)
        return kotlinx.serialization.json.buildJsonObject {
            put("name", kotlinx.serialization.json.JsonPrimitive(r.fullName.substringAfter('/')))
            put("description", kotlinx.serialization.json.JsonPrimitive(r.description))
            put("homepage", kotlinx.serialization.json.JsonPrimitive(r.homepage))
            put("topics", kotlinx.serialization.json.JsonArray(r.topics.map { kotlinx.serialization.json.JsonPrimitive(it) }))
            put("visibility", kotlinx.serialization.json.JsonPrimitive("public"))
            put("default_branch", kotlinx.serialization.json.JsonPrimitive("main"))
            listOf("has_issues", "has_wiki", "has_discussions", "allow_squash_merge", "allow_merge_commit").forEach { put(it, kotlinx.serialization.json.JsonPrimitive(true)) }
            listOf("has_projects", "allow_rebase_merge", "allow_auto_merge", "delete_branch_on_merge", "archived").forEach { put(it, kotlinx.serialization.json.JsonPrimitive(false)) }
        }
    }

    fun languages() = listOf("Kotlin" to 182_000L, "Java" to 12_000L, "Shell" to 2_400L, "HTML" to 900L)

    val readme = """
        # Ink

        Markdown rendering for **Jetpack Compose**: headings, tables, task lists and SVG images.

        - [x] Tables
        - [x] Task lists
        - [ ] Footnotes

        ## Getting started

        ```kotlin
        // one call, the rest is defaults
        Markdown(content = "# Hello", modifier = Modifier.fillMaxWidth())
        ```

        | Block | Status | Notes |
        | :-- | :-: | --- |
        | Tables | ✅ | columns as wide as their text |
        | Images | ✅ | SVG, GIF and sizes from HTML |
        | Math | 🚧 | inline and display |

        <details>
        <summary>Supported platforms</summary>

        <ul><li>Android 7 and up</li><li>Desktop</li></ul>

        </details>

        Press <kbd>Ctrl</kbd> + <kbd>K</kbd> to search.

        See the [guide](docs/guide.md) and the [changelog](CHANGELOG.md).
    """.trimIndent()

    private val sources = mapOf(
        "README.md" to readme,
        "build.gradle.kts" to "plugins {\n    kotlin(\"jvm\") version \"2.5.0\"\n}\n\ndependencies {\n    implementation(\"org.jetbrains:markdown:0.7.3\")\n    testImplementation(\"junit:junit:4.13.2\")\n}\n",
        "src/main/kotlin/ink/Markdown.kt" to """
            package ink

            import androidx.compose.runtime.Composable

            /** Renders [content] as Markdown. Images load lazily. */
            @Composable
            fun Markdown(content: String, tabWidth: Int = 4) {
                val blocks = Parser(tabWidth).parse(content)
                for (block in blocks) {
                    when (block) {
                        is Block.Heading -> Heading(block.level, block.text)
                        is Block.Code -> CodeBlock(block.text, language = block.language ?: "text")
                        else -> Paragraph(block.toString())
                    }
                }
                // A very long line, to try scrolling sideways and wrapping: the quick brown fox jumps over the lazy dog again and again and again.
                val answer = 42 * 0x10 + 3.5f
            }
        """.trimIndent() + "\n",
        "src/main/kotlin/ink/Parser.kt" to "package ink\n\nclass Parser(private val tabWidth: Int) {\n\tfun parse(text: String): List<Block> {\n\t\treturn text.split(\"\\n\\n\").map { Block.Paragraph(it) }\n\t}\n}\n",
        "docs/guide.md" to "# Guide\n\nInk turns Markdown into Compose.\n\n![Logo](logo.svg)\n\nBack to the [README](../README.md).\n",
        "docs/logo.svg" to LOGO,
        "src/test/kotlin/ink/SvgTest.kt" to """
            package ink

            import org.junit.Assert.assertEquals
            import org.junit.Test

            class SvgTest {
                private val icon = "<svg viewBox='0 0 24 24'/>"

                @Test
                fun rendersViewBox() {
                    val image = Svg.decode(icon)

                    assertEquals(24, image.width)
                }
            }
        """.trimIndent() + "\n",
        "docs/logo-dark.svg" to LOGO,
        "CHANGELOG.md" to "# Changelog\n\n## 2.1.0\n\n- SVG images\n- Task lists\n",
        "CONTRIBUTING.md" to "# Contributing\n\nSmall fixes are welcome straight away. For anything larger, please open an issue first.\n\n1. Fork and clone\n2. `./gradlew test`\n3. Open a pull request\n",
        "LICENSE" to "Apache License\nVersion 2.0, January 2004\nhttp://www.apache.org/licenses/\n\nLicensed under the Apache License, Version 2.0 (the \"License\"); you may not use\nthis file except in compliance with the License.\n",
        "SECURITY.md" to "# Security\n\nPlease report problems in private, under **Security** in this repository.\n",
        ".github/workflows/ci.yml" to "name: CI\non:\n  push:\n    branches: [main]\njobs:\n  test:\n    runs-on: ubuntu-latest\n    steps:\n      - uses: actions/checkout@v4\n      - run: ./gradlew test # all tests\n",
    )

    fun paths(): List<String> = sources.keys.toList()

    fun contents(path: String): Contents? {
        sources[path]?.let { text ->
            val bytes = text.toByteArray()
            return Contents.File(FileBlob(path.substringAfterLast('/'), path, bytes.size.toLong(), "demo${path.hashCode()}", bytes, null, null))
        }
        val prefix = if (path.isEmpty()) "" else "$path/"
        val children = sources.keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }
        if (children.isEmpty()) return null
        val entries = children.map { it.substringBefore('/') to ('/' in it) }.distinct().map { (name, dir) ->
            val full = prefix + name
            Entry(name, full, if (dir) EntryType.DIR else EntryType.FILE, sources[full]?.length?.toLong() ?: 0, "demo")
        }
        return Contents.Folder(ReposJson.sortEntries(entries))
    }

    fun branches(repo: String): List<Branch> =
        (listOf(Branch("main", "a1b2c3d4e5f6a7b8c9d0a1b2c3d4e5f6a7b8c9d0", true), Branch("feature/svg-images", "b2c3d4e5f6a7b8c9d0a1b2c3d4e5f6a7b8c9d0a1", false), Branch("fix/tables", "c3d4e5f6a7b8c9d0a1b2c3d4e5f6a7b8c9d0a1b2", false)) +
            extraBranches[repo].orEmpty()).filterNot { "$repo:${it.name}" in deletedBranches }

    fun tags() = listOf(Tag("v2.1.0", "d4e5f6a7b8c9d0a1b2c3d4e5f6a7b8c9d0a1b2c3"), Tag("v2.0.0", "e5f6a7b8c9d0a1b2c3d4e5f6a7b8c9d0a1b2c3d4"))

    fun refDetails(names: List<String>): Map<String, RefDetail> = names.withIndex().associate { (i, n) ->
        n to RefDetail(ago(2 + i * 31), if (i % 2 == 0) "coral" else "drift", if (n == "feature/svg-images") 42 else null)
    }

    fun commits(): List<CommitItem> = listOf(
        CommitItem("a1b2c3d4e5f6a7b8c9d0a1b2c3d4e5f6a7b8c9d0", "Render SVG images\n\nUses Coil's SVG decoder.", "Coral", "coral", null, ago(2), true),
        CommitItem("f1e2d3c4b5a6f1e2d3c4b5a6f1e2d3c4b5a6f1e2", "Fix table borders in dark mode", "Drift", "drift", null, ago(9), false),
        CommitItem("0a1b2c3d4e5f0a1b2c3d4e5f0a1b2c3d4e5f0a1b", "Bump coil to 3.7.0", "dependabot[bot]", "dependabot[bot]", null, ago(30), true),
        CommitItem("9f8e7d6c5b4a9f8e7d6c5b4a9f8e7d6c5b4a9f8e", "Add task lists", "Coral", "coral", null, ago(80), true),
    )

    fun releases(): List<Release> = listOf(
        Release(
            "v2.1.0", "Ink 2.1", "## What's new\n\n- SVG images render everywhere\n- Task lists\n\n**Full changelog**: v2.0.0...v2.1.0",
            draft = false, prerelease = false, publishedAt = ago(50), author = "coral",
            assets = listOf(Asset("ink-2.1.0.aar", 284_000, 1_203, "https://example.com/ink-2.1.0.aar"), Asset("ink-2.1.0-sources.jar", 96_000, 87, "https://example.com/ink-2.1.0-sources.jar")),
            webUrl = "${Hosts.web}/example/ink/releases/tag/v2.1.0",
        ),
        Release("v2.1.0-rc1", null, "First release candidate.", draft = false, prerelease = true, publishedAt = ago(200), author = "coral", assets = emptyList(), webUrl = "${Hosts.web}/example/ink/releases/tag/v2.1.0-rc1"),
        Release("v2.0.0", "Ink 2.0", "A new parser.", draft = false, prerelease = false, publishedAt = ago(900), author = "drift", assets = emptyList(), webUrl = "${Hosts.web}/example/ink/releases/tag/v2.0.0"),
    )

    fun people(): List<Person> = listOf(Person("coral", null, contributions = 412), Person("drift", null, contributions = 87), Person("dependabot[bot]", null, contributions = 31), Person("example", null, isOrganization = true))

    fun stargazers(): List<Person> = people().filter { !it.isOrganization && !isBot(it.login) }.mapIndexed { i, p -> p.copy(contributions = null, since = ago(200 - i * 170)) }

    fun pulls(state: String): List<PullItem> = listOf(
        PullItem(42, "Render SVG images in markdown", ItemState.OPEN, "coral", ago(1), false),
        PullItem(57, "Bump coil to 3.7.0", ItemState.MERGED, "dependabot[bot]", ago(40), false),
        PullItem(61, "Footnotes", ItemState.DRAFT, "drift", ago(60), true),
        PullItem(12, "Old experiment", ItemState.CLOSED, "coral", ago(700), false),
    ).filter {
        when (state) {
            "open" -> it.state == ItemState.OPEN || it.state == ItemState.DRAFT
            "closed" -> it.state == ItemState.CLOSED || it.state == ItemState.MERGED
            else -> true
        }
    }

    fun search(scope: SearchScope, query: String): SearchPage<SearchHit> {
        val q = query.lowercase().split(' ').filter { it.isNotBlank() && ':' !in it }
        fun hit(text: String) = q.isEmpty() || q.any { text.lowercase().contains(it) }
        val items: List<SearchHit> = when (scope) {
            SearchScope.REPOSITORIES -> repos.filter { hit(it.fullName + " " + it.description) }.map { SearchHit.RepoHit(it) }
            SearchScope.ISSUES -> listOf(
                WorkItem("example/ink", 42, "Render SVG images in markdown", ItemState.OPEN, true, "coral", ago(1), 3, "${Hosts.web}/example/ink/pull/42"),
                WorkItem("example/reef", 17, "Swipe gestures feel too sensitive", ItemState.OPEN, false, "drift", ago(3), 5, "${Hosts.web}/example/reef/issues/17"),
                WorkItem("example/kelp", 31, "Crash when opening a large diff", ItemState.CLOSED, false, "coral", ago(30), 2, "${Hosts.web}/example/kelp/issues/31"),
            ).filter { hit(it.title) || q.isEmpty() }.ifEmpty { emptyList() }.map { SearchHit.IssueHit(it) }
            SearchScope.CODE -> listOf(
                SearchHit.Code(CodeHit("example/ink", "src/main/kotlin/ink/Markdown.kt", "demo", listOf(Fragment("fun Markdown(content: String, tabWidth: Int = 4) {\n    val blocks = Parser(tabWidth).parse(content)", listOf(4..11))))),
                SearchHit.Code(CodeHit("example/ink", "src/main/kotlin/ink/Parser.kt", "demo", listOf(Fragment("class Parser(private val tabWidth: Int) {", listOf(6..11))))),
            )
            SearchScope.USERS -> people().filter { hit(it.login) }.map { SearchHit.User(it) }
            SearchScope.COMMITS -> commits().filter { hit(it.message) }.map { SearchHit.Commit("example/ink", it) }
            SearchScope.DISCUSSIONS -> io.github.professorengineergit.tentako.features.people.PeopleDemo.discussions("example/ink", null)
                .filter { hit(it.title) }.map { SearchHit.Discussion(it) }
        }
        return SearchPage(items.size, false, items)
    }

    private const val LOGO = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 64 64\" width=\"120\" height=\"120\">" +
        "<circle cx=\"32\" cy=\"32\" r=\"28\" fill=\"#8250df\"/><path d=\"M20 40 Q32 12 44 40\" stroke=\"#fff\" stroke-width=\"5\" fill=\"none\" stroke-linecap=\"round\"/></svg>"
}
