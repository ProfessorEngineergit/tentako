package io.github.professorengineergit.tentako.features.actions

import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.Annotation
import io.github.professorengineergit.tentako.core.AnnotationLevel
import io.github.professorengineergit.tentako.core.Artifact
import io.github.professorengineergit.tentako.core.Branch
import io.github.professorengineergit.tentako.core.Environment
import io.github.professorengineergit.tentako.core.Job
import io.github.professorengineergit.tentako.core.PendingDeployment
import io.github.professorengineergit.tentako.core.RunState
import io.github.professorengineergit.tentako.core.Step
import io.github.professorengineergit.tentako.core.Workflow
import io.github.professorengineergit.tentako.core.WorkflowRun
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** demo changes live here, in memory */
object ActionsDemo {
    private const val MINUTE = 60_000L
    private val start = System.currentTimeMillis()
    private fun ago(minutes: Int) = start - minutes * MINUTE

    /** act like accepted changes */
    val applied = MutableStateFlow<Set<String>>(emptySet())
    fun apply(tag: String) = applied.update { it + tag }

    fun workflows(repo: String) = listOf(
        Workflow(1, "CI", ".github/workflows/ci.yml", "active", "${Hosts.web}/$repo/actions/workflows/ci.yml"),
        Workflow(2, "Release", ".github/workflows/release.yml", "active", "${Hosts.web}/$repo/actions/workflows/release.yml"),
        Workflow(3, "CodeQL", ".github/workflows/codeql.yml", "disabled_manually", "${Hosts.web}/$repo/actions/workflows/codeql.yml"),
        Workflow(4, "Nightly", ".github/workflows/nightly.yml", "disabled_inactivity", "${Hosts.web}/$repo/actions/workflows/nightly.yml"),
    )

    private fun run(
        repo: String, id: Long, workflow: Long, name: String, title: String, number: Int, event: String, state: RunState,
        branch: String, actor: String, minutesAgo: Int, minutes: Int, attempt: Int = 1, fork: String? = null, pr: Int? = null,
    ) = WorkflowRun(
        id = id, repository = repo, workflowId = workflow, name = name, title = title, number = number, attempt = attempt,
        event = event, state = state, branch = branch, sha = "3f2a9c1d8e7b6a5f4e3d2c1b0a9f8e7d6c5b4a39".take(40),
        actor = actor, triggeringActor = actor, createdAt = ago(minutesAgo), startedAt = ago(minutesAgo),
        updatedAt = ago(minutesAgo - minutes), commitMessage = "$title\n\nSigned-off-by: $actor",
        path = ".github/workflows/${if (workflow == 2L) "release" else "ci"}.yml",
        pullRequests = listOfNotNull(pr), headRepository = fork ?: repo,
        webUrl = "${Hosts.web}/$repo/actions/runs/$id",
    )

    fun runs(repo: String): List<WorkflowRun> = listOf(
        run(repo, 9001, 1, "CI", "Render SVG images in markdown", 412, "pull_request", RunState.IN_PROGRESS, "svg-images", "mona", 4, 4, pr = 42),
        run(repo, 9002, 1, "CI", "Fix typo in README", 411, "pull_request", RunState.ACTION_REQUIRED, "patch-1", "first-timer", 20, 0, fork = "first-timer/ink", pr = 61),
        run(repo, 9003, 2, "Release", "Release 2.1.0", 37, "workflow_dispatch", RunState.WAITING, "main", "you", 35, 6),
        run(repo, 9004, 1, "CI", "Bump coil to 3.7.0", 410, "push", RunState.FAILURE, "main", "you", 90, 7, attempt = 2),
        run(repo, 9005, 1, "CI", "Add dark theme for code blocks", 409, "push", RunState.SUCCESS, "main", "octocat", 180, 6),
        run(repo, 9006, 1, "CI", "Swipe gestures feel too sensitive", 408, "pull_request", RunState.CANCELLED, "swipe", "hubot", 300, 2, pr = 17),
        run(repo, 9007, 1, "CI", "Docs only", 407, "push", RunState.SKIPPED, "docs", "mona", 600, 0),
        run(repo, 9008, 1, "CI", "Queue: update dependencies", 413, "schedule", RunState.QUEUED, "main", "github-actions", 1, 0),
        run(repo, 9009, 1, "CI", "Crash when opening a large diff", 406, "push", RunState.SUCCESS, "main", "you", 1500, 8),
    )

    fun jobs(repo: String, run: WorkflowRun): List<Job> {
        fun job(id: Long, name: String, state: RunState, started: Int, steps: List<Pair<String, RunState>>): Job {
            val begin = run.startedAt?.plus(started * MINUTE) ?: run.createdAt
            var t = begin
            val list = steps.mapIndexed { i, (stepName, s) ->
                val from = t
                t += if (s == RunState.SKIPPED) 0 else 20_000L
                Step(i + 1, stepName, s, if (s == RunState.QUEUED) null else from / 1000 * 1000, if (s.isActive) null else t / 1000 * 1000)
            }
            return Job(
                id, run.id, name, state, if (state == RunState.QUEUED) null else begin, if (state.isActive) null else t,
                list, listOf("ubuntu-latest"), "GitHub Actions 12", id, "${Hosts.web}/$repo/actions/runs/${run.id}/job/$id",
            )
        }
        val ok = RunState.SUCCESS
        val base = listOf("Set up job" to ok, "Run actions/checkout@v4" to ok, "Set up JDK 17" to ok)
        return when (run.state) {
            RunState.FAILURE -> listOf(
                job(run.id * 10 + 1, "lint", ok, 0, base + listOf("Run ./gradlew lint" to ok, "Complete job" to ok)),
                job(run.id * 10 + 2, "test (ubuntu-latest)", RunState.FAILURE, 0, base + listOf("Run ./gradlew test" to RunState.FAILURE, "Upload reports" to RunState.SKIPPED, "Post Run actions/checkout@v4" to ok, "Complete job" to ok)),
                job(run.id * 10 + 3, "build", RunState.SKIPPED, 0, emptyList()),
            )
            RunState.IN_PROGRESS -> listOf(
                job(run.id * 10 + 1, "lint", ok, 0, base + listOf("Run ./gradlew lint" to ok, "Complete job" to ok)),
                job(run.id * 10 + 2, "test (ubuntu-latest)", RunState.IN_PROGRESS, 0, base + listOf("Run ./gradlew test" to RunState.IN_PROGRESS, "Complete job" to RunState.QUEUED)),
                job(run.id * 10 + 3, "build", RunState.QUEUED, 0, emptyList()),
            )
            RunState.WAITING -> listOf(
                job(run.id * 10 + 1, "build", ok, 0, base + listOf("Run ./gradlew assembleRelease" to ok, "Complete job" to ok)),
                job(run.id * 10 + 2, "deploy (production)", RunState.WAITING, 0, emptyList()),
            )
            RunState.ACTION_REQUIRED, RunState.QUEUED, RunState.SKIPPED -> emptyList()
            else -> listOf(
                job(run.id * 10 + 1, "lint", run.state, 0, base + listOf("Run ./gradlew lint" to run.state, "Complete job" to run.state)),
                job(run.id * 10 + 2, "test (ubuntu-latest)", run.state, 0, base + listOf("Run ./gradlew test" to run.state, "Complete job" to run.state)),
            )
        }
    }

    fun annotations(repo: String, job: Job): List<Annotation> = if (job.state != RunState.FAILURE) emptyList() else listOf(
        Annotation(
            "src/test/kotlin/ink/SvgTest.kt", 13, 13, AnnotationLevel.FAILURE, "SvgTest.rendersViewBox",
            "expected:<24> but was:<0>", "${Hosts.web}/$repo/blob/3f2a9c1d8e7b6a5f4e3d2c1b0a9f8e7d6c5b4a39/src/test/kotlin/ink/SvgTest.kt",
        ),
        Annotation(".github", 0, 0, AnnotationLevel.FAILURE, null, "Process completed with exit code 1.", null),
        Annotation(
            "build.gradle.kts", 6, 6, AnnotationLevel.WARNING, null, "A newer version of org.jetbrains:markdown is available",
            "${Hosts.web}/$repo/blob/3f2a9c1d8e7b6a5f4e3d2c1b0a9f8e7d6c5b4a39/build.gradle.kts",
        ),
    )

    fun artifacts(run: WorkflowRun): List<Artifact> = if (run.state.isActive && run.state != RunState.WAITING) emptyList() else listOf(
        Artifact(1, "test-reports", 1_284_331, false, start + 89L * 24 * 60 * MINUTE),
        Artifact(2, "app-debug.apk", 18_734_112, false, start + 89L * 24 * 60 * MINUTE),
        Artifact(3, "coverage", 402_113, true, ago(60 * 24)),
    )

    fun pendingDeployments(run: WorkflowRun): List<PendingDeployment> = if (run.state != RunState.WAITING) emptyList() else listOf(
        PendingDeployment(Environment(77, "production", "${Hosts.web}/${run.repository}/deployments/production"), true, 0, listOf("you", "release-team")),
    )

    fun branches() = listOf(Branch("main", true), Branch("release/2.1", true), Branch("svg-images", false), Branch("swipe", false))

    fun workflowFile(path: String): String = if (path.endsWith("release.yml")) RELEASE_YAML else CI_YAML

    private val CI_YAML = """
        name: CI
        on:
          push:
            branches: [main]
          pull_request:
          workflow_dispatch:
        jobs:
          test:
            runs-on: ubuntu-latest
    """.trimIndent()

    private val RELEASE_YAML = """
        name: Release
        on:
          workflow_dispatch:
            inputs:
              version:
                description: 'Version to release, e.g. 2.1.0'
                required: true
              channel:
                description: Where to publish
                type: choice
                options: [stable, beta, nightly]
                default: beta
              dry_run:
                description: Only build, do not publish
                type: boolean
                default: true
              build_number:
                description: Build number
                type: number
              target:
                description: Deployment environment
                type: environment
                default: staging
        jobs:
          release:
            runs-on: ubuntu-latest
    """.trimIndent()

    private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'0000Z'").withZone(ZoneOffset.UTC)

    /** like a failing Gradle test run */
    fun log(job: Job): String {
        val lines = mutableListOf<Pair<Long, String>>()
        val steps = job.steps.filter { it.startedAt != null && it.state != RunState.SKIPPED }
        steps.forEach { step ->
            var t = step.startedAt!! + 300
            fun add(text: String) { lines += t to text; t += 150 }
            when {
                step.name == "Set up job" -> {
                    add("Current runner version: '2.321.0'")
                    add("##[group]Operating System")
                    add("Ubuntu"); add("24.04.1"); add("LTS")
                    add("##[endgroup]")
                    add("##[group]Runner Image")
                    add("Image: ubuntu-24.04"); add("Version: 20261208.1.0")
                    add("##[endgroup]")
                    add("Prepare workflow directory")
                    add("Download action repository 'actions/checkout@v4' (SHA:11bd71901bbe5b1630ceea73d27597364c9af683)")
                    add("Complete job name: ${job.name}")
                }
                step.name.startsWith("Run ./gradlew test") -> {
                    add("##[group]Run ./gradlew test")
                    add("\u001B[36;1m./gradlew test\u001B[0m")
                    add("shell: /usr/bin/bash -e {0}")
                    add("##[endgroup]")
                    add("Starting a Gradle Daemon (subsequent builds will be faster)")
                    add("> Task :core:compileKotlin")
                    add("> Task :core:test")
                    repeat(30) { add("\u001B[32mPASSED\u001B[0m io.example.ink.MarkdownTest > case$it()") }
                    add("\u001B[31;1mFAILED\u001B[0m io.example.ink.SvgTest > rendersViewBox()")
                    add("    java.lang.AssertionError: expected:<24> but was:<0>")
                    add("        at org.junit.Assert.fail(Assert.java:89)")
                    add("        at io.example.ink.SvgTest.rendersViewBox(SvgTest.kt:13)")
                    add("##[warning]A newer version of org.jetbrains:markdown is available")
                    add("\u001B[1m31 tests completed, 1 failed\u001B[0m")
                    add("> Task :core:test \u001B[38;5;196mFAILED\u001B[0m")
                    add("FAILURE: Build failed with an exception.")
                    add("##[error]Process completed with exit code 1.")
                }
                step.name.startsWith("Run ") -> {
                    add("##[group]${step.name}")
                    add("with:")
                    add("  repository: example/ink")
                    add("  fetch-depth: 1")
                    add("##[endgroup]")
                    add("[command]/usr/bin/git version")
                    add("git version 2.47.1")
                    add("\u001B[1;32mBUILD SUCCESSFUL\u001B[0m in 41s")
                }
                step.name.startsWith("Set up JDK") -> {
                    add("##[group]Run actions/setup-java@v4")
                    add("with:"); add("  distribution: temurin"); add("  java-version: 17")
                    add("##[endgroup]")
                    add("Java configuration:"); add("  Distribution: temurin"); add("  Version: 17.0.13+11")
                }
                step.name.startsWith("Post ") -> {
                    add("Post job cleanup.")
                    add("[command]/usr/bin/git config --local --name-only --get-regexp core\\.sshCommand")
                }
                step.name == "Complete job" -> {
                    add("Cleaning up orphan processes")
                }
                else -> add(step.name)
            }
        }
        return lines.joinToString("\n", postfix = "\n") { (t, text) -> STAMP.format(Instant.ofEpochMilli(t)) + " " + text }
    }
}
