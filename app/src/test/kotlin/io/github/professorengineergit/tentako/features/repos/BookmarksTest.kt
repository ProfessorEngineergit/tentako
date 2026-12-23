package io.github.professorengineergit.tentako.features.repos

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarksTest {
    @Test
    fun roundTripAndRoute() {
        val items = listOf(CodeBookmark("a/b", "feature/x", "src/A.kt", false), CodeBookmark("a/b", "main", "src", true))
        assertEquals(items, CodeBookmarks.decode(CodeBookmarks.encode(items)))
        assertEquals(emptyList<CodeBookmark>(), CodeBookmarks.decode("broken"))
        assertEquals(RepoPage.Code("a/b", CodeKind.BLOB, "feature/x", listOf("src", "A.kt")), RepoPaths.decode(items[0].route()))
        assertEquals(RepoPage.Bookmarks, RepoPaths.decode(listOf("bookmarks")))
    }

    @Test
    fun longListsSayThereIsMore() {
        val body = """{"data":{"viewer":{"lists":{"nodes":[
            {"id":"1","name":"Long","items":{"pageInfo":{"hasNextPage":true,"endCursor":"MTAw"},"nodes":[]}},
            {"id":"2","name":"Short","items":{"pageInfo":{"hasNextPage":false,"endCursor":"NQ"},"nodes":[]}}]}}}}"""
        assertEquals(listOf("MTAw", null), StarsSource.parseLists(body).map { it.next })
        val page = """{"data":{"node":{"id":"1","name":"Long","items":{"pageInfo":{"hasNextPage":false,"endCursor":null},"nodes":[{"nameWithOwner":"a/b"}]}}}}"""
        assertEquals(listOf("a/b"), StarsSource.parseListPage(page)?.repos?.map { it.fullName })
    }
}
