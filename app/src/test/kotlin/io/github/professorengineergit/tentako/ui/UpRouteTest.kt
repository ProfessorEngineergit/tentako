package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.features.repos.CodeKind
import io.github.professorengineergit.tentako.features.repos.RepoPaths
import org.junit.Assert.assertEquals
import org.junit.Test

class UpRouteTest {
    private fun screen(path: List<String>) = Route.Screen("repos", path)
    private val repo = screen(listOf("a/b"))
    private fun tree(path: String) = screen(RepoPaths.code("a/b", CodeKind.TREE, "main", path))
    private fun file(path: String) = screen(RepoPaths.code("a/b", CodeKind.BLOB, "main", path))
    private fun parent(path: String) = screen(RepoPaths.parent("a/b", "main", path))

    @Test
    fun climbsFromFileToRepository() {
        assertEquals(tree("src/main"), parent("src/main/A.kt"))
        assertEquals(tree("src"), parent("src/main"))
        assertEquals(tree(""), parent("src"))
        assertEquals(repo, parent(""))
    }

    @Test
    fun dropsEverythingOpenedSince() {
        val stack = listOf(Route.Explore, repo, tree(""), tree("src"), file("src/A.kt"), file("src/B.kt"))
        assertEquals(listOf(Route.Explore, repo, tree(""), tree("src")), upRoute(stack, tree("src")))
        assertEquals(listOf(Route.Explore, repo), upRoute(stack, repo))
    }

    @Test
    fun takesThePlaceOfAFileOpenedFromElsewhere() {
        assertEquals(listOf(Route.Inbox, tree("src")), upRoute(listOf(Route.Inbox, file("src/A.kt")), tree("src")))
    }
}
