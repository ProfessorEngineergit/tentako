package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.features.issues.Reaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleParseTest {
    private fun fixture(name: String) = javaClass.getResource("/people/$name")!!.readText()

    @Test fun gist() {
        val g = PeopleParse.gist(fixture("gist.json"))!!
        assertEquals("aa5a315d61ae9438b18d", g.id)
        assertEquals("octocat", g.owner)
        assertFalse(g.public)
        assertEquals("Hello World Examples", g.title)
        assertEquals("bb5a315d61ae9438b18d", g.forkOf)
        assertEquals(2, g.comments)
        assertEquals(listOf("hello_world.rb", "README.md"), g.files.map { it.filename })
        assertTrue(g.files[1].isMarkdown)
        assertTrue(g.files[1].truncated)
        assertEquals("https://gist.github.com/octocat/aa5a315d61ae9438b18d", g.url)
    }

    @Test fun repositories() {
        val repos = PeopleParse.repos(fixture("repos.json"))
        assertEquals("octocat/Hello-World", repos[0].fullName)
        assertEquals(80, repos[0].stars)
        assertNull(repos[1].description)
        assertTrue(repos[1].isPrivate && repos[1].isFork && repos[1].isArchived)
    }

    @Test fun profile() {
        val p = PeopleParse.profile(fixture("profile.json"))!!
        assertEquals("octocat", p.login)
        assertEquals("The Octocat", p.name)
        assertNull(p.bio)
        assertNull(p.email)
        assertEquals("they/them", p.pronouns)
        assertEquals(18000, p.followers)
        assertTrue(p.viewerIsFollowing)
        assertEquals(":coffee:", p.status!!.emoji)
        assertTrue(p.status!!.busy)
        assertEquals(listOf("github"), p.organizations.map { it.login })
        assertEquals(2, p.pinned.size)
        assertTrue(p.pinned[1].isGist)
        assertEquals("hello_world.rb", p.pinned[1].title)
        assertEquals(8, p.repositoryCount)
        assertFalse(p.isOrganization)
    }

    @Test fun discussion() {
        val d = PeopleParse.discussion(fixture("discussion.json"), "octo/repo")!!
        assertEquals("D_kwDOABC", d.id)
        assertTrue(d.answerable && d.answered && d.viewerHasUpvoted)
        assertEquals(mapOf(Reaction.THUMBS_UP to 3), d.reactions.counts)
        val answer = d.comments.single()
        assertEquals("ghost", answer.author)
        assertTrue(answer.isAnswer && answer.viewerCanUnmarkAsAnswer)
        assertEquals("Thanks!", answer.replies.single().body)
        assertEquals(mapOf(Reaction.HEART to 1), answer.replies.single().reactions.counts)
    }

    @Test fun searchedDiscussions() {
        val list = PeopleParse.discussions(fixture("search_discussions.json"), null)
        assertEquals(1, list.size)
        assertEquals("github/roadmap", list[0].repository)
        assertEquals(3, list[0].comments)
    }

    @Test fun pinnedDiscussionsKeepTheirOrder() {
        fun node(number: Int, title: String) = """{"gradientStopColors":["58A6FF","BC8CFF"],"discussion":{"number":$number,"title":"$title","author":{"__typename":"User","login":"coral"},"comments":{"totalCount":2},"category":{"name":"Announcements","emoji":":mega:"}}}"""
        val body = """{"data":{"repository":{"pinnedDiscussions":{"nodes":[${node(95, "Help")},null,{"discussion":null},${node(137, "News")}]}}}}"""
        val list = PeopleParse.pinnedDiscussions(body, "octo/repo")
        assertEquals(listOf(95, 137), list.map { it.number })
        assertEquals("octo/repo", list[0].repository)
        assertEquals("Announcements", list[1].category)
        assertEquals(listOf("58A6FF", "BC8CFF"), list[1].gradient)
        assertTrue(PeopleParse.pinnedDiscussions("""{"data":{"repository":null}}""", "octo/repo").isEmpty())
    }

    @Test fun readmeIsDecoded() {
        assertEquals("# Hi\n", PeopleParse.readme("{\"content\":\"IyBIaQo=\\n\",\"encoding\":\"base64\"}")?.text)
    }

    @Test
    fun profileWithoutAnAccount() {
        val p = PeopleParse.publicProfile("""{"login":"mona","name":"","type":"User","bio":null,"blog":"mona.dev","followers":3,"public_repos":7,"public_gists":2,"hireable":null}""")!!
        assertEquals(listOf("mona", null, "mona.dev", 3, 7, 2, false), listOf(p.login, p.name, p.websiteUrl, p.followers, p.repositoryCount, p.gistCount, p.isOrganization))
        assertEquals(null, PeopleParse.publicProfile("{}"))
        assertEquals(listOf("octo/ink"), PeopleParse.foundRepos("""{"total_count":1,"items":[{"full_name":"octo/ink","stargazers_count":5}]}""").map { it.fullName })
        assertEquals(emptyList<RepoSummary>(), PeopleParse.foundRepos("{}"))
    }

    @Test fun followed() {
        val body = """{"data":{"u0":{"viewerIsFollowing":true,"viewerCanFollow":true},"u1":{"viewerIsFollowing":false,"viewerCanFollow":true},"u2":{"viewerIsFollowing":false,"viewerCanFollow":false},"u3":null}}"""
        assertEquals(mapOf("ann" to true, "bob" to false), PeopleParse.followed(body, listOf("ann", "bob", "me", "gone")))
    }

    @Test fun gistCodeKeepsItsText() {
        val text = "fun main() {\n\tprintln(1)\n}"
        val coloured = highlighted(text, "a.kt", io.github.professorengineergit.tentako.features.repos.CodeColors.Dark)
        assertEquals(text, coloured.text)
        assertTrue(coloured.spanStyles.isNotEmpty())
        assertTrue(highlighted(text, "notes", io.github.professorengineergit.tentako.features.repos.CodeColors.Dark).spanStyles.isEmpty())
    }
}
