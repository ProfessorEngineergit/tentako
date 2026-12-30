package io.github.professorengineergit.tentako.features.people

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.professorengineergit.tentako.background.ReleaseRules
import io.github.professorengineergit.tentako.background.WatchedRelease
import io.github.professorengineergit.tentako.screenshots.TestApplication
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = TestApplication::class)
class StarReleasesTest {
    private fun release(repo: String, tag: String, at: Long, name: String = "") = WatchedRelease(repo, tag, name, false, at, "https://github.com/$repo/releases/tag/$tag")

    @Test fun newestFirstOverAllRepositories() {
        val found = listOf(release("a/a", "v2", 30), release("a/a", "v1", 10), release("b/b", "v9", 20), release("a/a", "v2", 30))
        assertEquals(listOf("a/a@v2", "b/b@v9", "a/a@v1"), StarReleases.newestFirst(found).map { it.id })
    }

    @Test fun keepsGitHubsIdForTheNotes() {
        val body = """{"data":{"viewer":{"items":{"pageInfo":{"hasNextPage":true,"endCursor":"c1"},"nodes":[{"nameWithOwner":"a/a","releases":{"nodes":[
            {"id":"RE_1","name":null,"tagName":"v1","isPrerelease":false,"isDraft":false,"publishedAt":"2026-12-01T00:00:00Z","url":"https://github.com/a/a/releases/tag/v1"}
        ]}},null]}}}}"""
        val page = ReleaseRules.parsePage(body)
        assertEquals("RE_1", page.releases.single().node)
        assertEquals("c1", page.next)
    }

    @Test fun readsTheNotes() {
        assertEquals(mapOf("RE_1" to "Hi", "RE_2" to ""), StarReleases.parseNotes("""{"data":{"nodes":[{"id":"RE_1","description":"Hi"},null,{},{"id":"RE_2","description":null}]}}"""))
    }

    @Test fun previewIsWholeBlocks() {
        assertEquals(NotesPreview("- one\n- **two**", false), notesPreview("<!-- made by a bot -->\r\n## What's Changed\r\n- one\r\n- **two**\r\n"))
        assertEquals(NotesPreview("Hi", true), notesPreview("Hi\n\n```kotlin\nval a = 1\n```"))
        // a heading with nothing under it
        assertEquals(NotesPreview("a\nb", true), notesPreview("a\nb\n## Next\n|x|y|"))
        assertEquals(6, notesPreview((1..20).joinToString("\n") { "- $it" }).text.lines().size)
        val long = notesPreview("word ".repeat(300))
        assertEquals(true, long.cut && long.text.length < 430 && long.text.endsWith("…"))
        assertEquals(NotesPreview("", false), notesPreview("![shot](https://x.y/z.png)"))
    }

    @Test fun titleNamesTheVersionOnce() {
        assertEquals("v1.2", releaseTitle(release("a/a", "v1.2", 0)))
        assertEquals("Ink 1.2", releaseTitle(release("a/a", "v1.2", 0, "Ink 1.2")))
        assertEquals("Softer swipes · v1.2", releaseTitle(release("a/a", "v1.2", 0, "Softer swipes")))
    }
}
