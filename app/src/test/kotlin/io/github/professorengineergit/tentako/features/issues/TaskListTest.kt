package io.github.professorengineergit.tentako.features.issues

import org.junit.Assert.assertEquals
import org.junit.Test

class TaskListTest {
    private val body = "Intro\r\n- [ ] first **big** one\r\n- [x] see [docs](https://a.b)\r\n```\r\n- [ ] only code\r\n```\r\n  1. [X] third\r\n- [] no\r\n- plain"

    @Test fun findsTasksOutsideOfCode() {
        val tasks = TaskList.of(body)
        assertEquals(listOf("first big one", "see docs", "third"), tasks.map { it.text })
        assertEquals(listOf(false, true, true), tasks.map { it.done })
    }

    @Test fun ticksOnlyChangeTheirMark() {
        val (first, second, third) = TaskList.of(body)
        assertEquals(body, TaskList.ticked(body, setOf(second.at, third.at)))
        assertEquals(body.replace("- [ ] first", "- [x] first").replace("- [x] see", "- [ ] see"), TaskList.ticked(body, setOf(first.at, third.at)))
    }
}
