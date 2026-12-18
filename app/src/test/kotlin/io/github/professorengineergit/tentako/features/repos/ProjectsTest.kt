package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.ItemState
import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectsTest {
    @Test fun parsesBoard() {
        val body = """{"data":{"node":{"id":"P1","title":"Roadmap","url":"u","field":{"id":"F","options":[{"id":"a","name":"Todo"},{"id":"b","name":"Done"}]},
            "items":{"nodes":[
              {"id":"I1","fieldValueByName":{"optionId":"b"},"content":{"__typename":"PullRequest","number":3,"title":"Fix","state":"MERGED","isDraft":false,"repository":{"nameWithOwner":"o/r"}}},
              {"id":"I2","fieldValueByName":null,"content":{"__typename":"DraftIssue","title":"Idea"}}
            ]}}}}"""
        val b = ProjectsSource.parseBoard(body)!!
        assertEquals(listOf("Todo", "Done"), b.columns.map { it.name })
        assertEquals("F", b.fieldId)
        assertEquals(ItemState.MERGED, b.cards[0].state)
        assertEquals("b", b.cards[0].optionId)
        assertEquals(null, b.cards[1].repository)
    }

    @Test fun parsesListWithOrganisations() {
        val body = """{"data":{"viewer":{"projectsV2":{"nodes":[{"id":"A","number":1,"title":"Mine","closed":false,"url":"","owner":{"login":"me"}}]},
            "organizations":{"nodes":[{"projectsV2":{"nodes":[{"id":"B","number":2,"title":"Team","closed":true,"url":"","owner":{"login":"org"}}]}}]}}}}"""
        assertEquals(listOf("A", "B"), ProjectsSource.parseList(body).map { it.id })
    }
}
