package io.github.professorengineergit.tentako.features.copilot

import org.junit.Assert.assertEquals
import org.junit.Test

class CopilotBodiesTest {
    @Test fun bodiesNameCopilotsBotLogins() {
        assertEquals("{\"assignees\":[\"copilot-swe-agent[bot]\"]}", CopilotBodies.assignees(CopilotFeature.AGENT))
        assertEquals("{\"reviewers\":[\"copilot-pull-request-reviewer[bot]\"]}", CopilotBodies.reviewers(CopilotFeature.REVIEWER))
    }
}
