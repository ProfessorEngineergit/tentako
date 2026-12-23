package io.github.professorengineergit.tentako.features.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkflowInputsTest {
    private val release = """
        name: Release   # ships the app
        run-name: Release ${'$'}{{ inputs.version }}

        "on":
          push:
            tags: ['v*']
          workflow_dispatch:
            inputs:
              version:
                description: 'Version to release, e.g. 2.1.0'
                required: true
                type: string
              channel:
                description: "Where to publish: store # or web"
                type: choice
                options:
                  - stable
                  - beta   # testers only
                  - 'nightly'
                default: beta
              dry_run:
                description: >
                  Only build,
                  do not publish
                type: boolean
                default: false
              retries:
                type: number
                default: 3
              target:
                type: environment
                required: false
              notes:
                description: |
                  Shown on the release page.
                  Markdown works.
        permissions:
          contents: write
        jobs:
          release:
            runs-on: ubuntu-latest
            steps:
              - uses: actions/checkout@v4
              - name: Build
                run: |
                  ./gradlew assembleRelease # not a comment for YAML
    """.trimIndent()

    @Test fun readsEveryInputType() {
        val spec = WorkflowInputs.parse(release)
        assertTrue(spec.supported)
        assertEquals(listOf("version", "channel", "dry_run", "retries", "target", "notes"), spec.inputs.map { it.name })
        val (version, channel, dryRun, retries, target, notes) = spec.inputs
        assertTrue(version.required)
        assertEquals("Version to release, e.g. 2.1.0", version.description)
        assertEquals(InputType.STRING, version.type)
        assertEquals(InputType.CHOICE, channel.type)
        assertEquals("Where to publish: store # or web", channel.description)
        assertEquals(listOf("stable", "beta", "nightly"), channel.options)
        assertEquals("beta", channel.initial)
        assertEquals(InputType.BOOLEAN, dryRun.type)
        assertEquals("Only build, do not publish", dryRun.description)
        assertEquals("false", dryRun.initial)
        assertEquals(InputType.NUMBER, retries.type)
        assertEquals("3", retries.initial)
        assertEquals(InputType.ENVIRONMENT, target.type)
        assertFalse(target.required)
        assertEquals("Shown on the release page.\nMarkdown works.", notes.description)
        assertNull(notes.default)
    }

    @Test fun checksValues() {
        val spec = WorkflowInputs.parse(release)
        assertEquals(InputProblem.REQUIRED, spec.inputs[0].problem(" "))
        assertNull(spec.inputs[0].problem("2.1.0"))
        assertEquals(InputProblem.NOT_A_NUMBER, spec.inputs[3].problem("three"))
        assertEquals(InputProblem.NOT_AN_OPTION, spec.inputs[1].problem("alpha"))
        assertNull(spec.inputs[2].problem("true"))
    }

    @Test fun shortFormsOfOn() {
        assertTrue(WorkflowInputs.parse("on: workflow_dispatch\njobs: {}").supported)
        assertTrue(WorkflowInputs.parse("on: [push, workflow_dispatch]\n").supported)
        assertFalse(WorkflowInputs.parse("on: [push, pull_request]\n").supported)
        val bare = WorkflowInputs.parse("on:\n  workflow_dispatch:\n  push:\n    branches: [main]\n")
        assertTrue(bare.supported)
        assertTrue(bare.inputs.isEmpty())
        assertFalse(WorkflowInputs.parse("on:\n  schedule:\n    - cron: '0 3 * * *'\n").supported)
        assertFalse(WorkflowInputs.parse("not: [valid").supported)
        assertFalse(WorkflowInputs.parse("").supported)
    }

    @Test fun sequencesOfMappingsAndFlowMappings() {
        val tree = MiniYaml.parse("steps:\n  - uses: a\n    with: {x: 1, y: 'two'}\n  - run: b\n") as Map<*, *>
        val steps = tree["steps"] as List<*>
        assertEquals("a", (steps[0] as Map<*, *>)["uses"])
        assertEquals(mapOf("x" to "1", "y" to "two"), (steps[0] as Map<*, *>)["with"])
        assertEquals("b", (steps[1] as Map<*, *>)["run"])
    }

    private operator fun <T> List<T>.component6() = this[5]

    @Test fun anEmptiedFieldIsSentWhenTheFileHasADefault() {
        val spec = WorkflowInputs.parse(
            "on:\n  workflow_dispatch:\n    inputs:\n      target:\n        default: production\n      note:\n        type: string\n      dry:\n        type: boolean\n",
        )
        assertEquals(mapOf("target" to "production", "dry" to "false"), spec.toSend(emptyMap()))
        assertEquals(mapOf("target" to "", "dry" to "true"), spec.toSend(mapOf("target" to "", "note" to "", "dry" to "true")))
    }

    @Test fun collectionsAndTextOverSeveralLines() {
        val spec = WorkflowInputs.parse(
            """
            on:
              push:
                branches: [
                  main,     # the usual one
                  'release/**'
                ]
              workflow_dispatch:
                inputs:
                  target:
                    description: Where to put it,
                      which can take
                      a while
                    type: choice
                    options: [staging,
                              production]
                  note:
                    description: "Shown to
                      everyone"
            env: {A: 1,
              B: 2}
            jobs: {}
            """.trimIndent(),
        )
        assertTrue(spec.supported)
        assertEquals(listOf("target", "note"), spec.inputs.map { it.name })
        assertEquals("Where to put it, which can take a while", spec.inputs[0].description)
        assertEquals(listOf("staging", "production"), spec.inputs[0].options)
        assertEquals("Shown to everyone", spec.inputs[1].description)
    }

    @Test fun anchorsAndAliases() {
        val spec = WorkflowInputs.parse(
            """
            x-target: &target
              type: choice
              options: &places
                - staging
                - production
            on:
              workflow_dispatch:
                inputs:
                  one: *target
                  two:
                    type: choice
                    options: *places
                  three:
                    <<: *target
                    default: production
            """.trimIndent(),
        )
        assertEquals(List(3) { listOf("staging", "production") }, spec.inputs.map { it.options })
        assertEquals("production", spec.inputs[2].default)
    }

    @Test fun aFileWeCannotReadIsNotCalledUnsupported() {
        assertFalse(WorkflowInputs.parse("on: [push, workflow_dispatch\njobs: {}\n").readable)
        assertTrue(WorkflowInputs.parse("on: push\njobs: {}\n").readable)
    }
}
