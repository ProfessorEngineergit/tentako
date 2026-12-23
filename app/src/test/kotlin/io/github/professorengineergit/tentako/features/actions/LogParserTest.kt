package io.github.professorengineergit.tentako.features.actions

import io.github.professorengineergit.tentako.core.JobLog
import io.github.professorengineergit.tentako.core.RunState
import io.github.professorengineergit.tentako.core.Step
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogParserTest {
    /** shaped like real `GET /actions/jobs/{id}/logs` output */
    private val log = """
        2026-01-15T10:00:01.1234567Z Current runner version: '2.321.0'
        2026-01-15T10:00:01.1300000Z ##[group]Operating System
        2026-01-15T10:00:01.1310000Z Ubuntu
        2026-01-15T10:00:01.1320000Z 24.04.1
        2026-01-15T10:00:01.1330000Z ##[endgroup]
        2026-01-15T10:00:01.5000000Z Complete job name: test
        2026-01-15T10:00:03.0000000Z ##[group]Run actions/checkout@v4
        2026-01-15T10:00:03.0010000Z with:
        2026-01-15T10:00:03.0020000Z   fetch-depth: 1
        2026-01-15T10:00:03.0030000Z ##[endgroup]
        2026-01-15T10:00:03.1000000Z [command]/usr/bin/git version
        2026-01-15T10:00:03.2000000Z git version 2.47.1
        2026-01-15T10:00:05.0000000Z ##[group]Run ./gradlew test
        2026-01-15T10:00:05.0010000Z [36;1m./gradlew test[0m
        2026-01-15T10:00:05.0020000Z ##[endgroup]
        2026-01-15T10:00:40.0000000Z [31;1mFAILED[0m SvgTest > rendersViewBox()
        2026-01-15T10:00:41.0000000Z ##[warning]'compileSdk' is deprecated
        2026-01-15T10:00:42.0000000Z ##[error]Process completed with exit code 1.
        2026-01-15T10:00:43.0000000Z Cleaning up orphan processes
    """.trimIndent().replace("[", "\u001B[").replace("#\u001B[", "#[").replace("\u001B[command]", "[command]").let { "\uFEFF" + it } + "\n"

    private fun at(time: String) = Instant.parse(time).toEpochMilli()

    private val steps = listOf(
        Step(1, "Set up job", RunState.SUCCESS, at("2026-01-15T10:00:01Z"), at("2026-01-15T10:00:03Z")),
        // checkout starts in the same second set-up ends, its "Run" line decides
        Step(2, "Run actions/checkout@v4", RunState.SUCCESS, at("2026-01-15T10:00:03Z"), at("2026-01-15T10:00:04Z")),
        Step(3, "Upload", RunState.SKIPPED, at("2026-01-15T10:00:04Z"), at("2026-01-15T10:00:04Z")),
        Step(4, "Run ./gradlew test", RunState.FAILURE, at("2026-01-15T10:00:05Z"), at("2026-01-15T10:00:42Z")),
        Step(5, "Complete job", RunState.SUCCESS, at("2026-01-15T10:00:43Z"), at("2026-01-15T10:00:43Z")),
    )

    @Test fun timestampsAndMarkersAreRead() {
        val line = LogParser.parseLine(1, "2026-01-15T10:00:42.1234567Z ##[error]Process completed with exit code 1.")!!
        assertEquals(LineKind.ERROR, line.kind)
        assertEquals("Process completed with exit code 1.", line.text)
        assertEquals(at("2026-01-15T10:00:42.123Z"), line.time)
        val plain = LogParser.parseLine(2, "no timestamp here")!!
        assertNull(plain.time)
        assertEquals("no timestamp here", plain.text)
        assertNull(LogParser.parseLine(3, "2026-01-15T10:00:42.1Z ##[endgroup]"))
        assertEquals(LineKind.COMMAND, LogParser.parseLine(4, "2026-01-15T10:00:42Z [command]/usr/bin/git version")!!.kind)
    }

    @Test fun linesAreSplitIntoStepsByTime() {
        val parsed = LogParser.parse(log, steps)
        assertEquals(listOf("Set up job", "Run actions/checkout@v4", "Run ./gradlew test", "Complete job"), parsed.sections.map { it.name })
        val setup = parsed.sections[0]
        assertEquals("Current runner version: '2.321.0'", setup.lines.first().text)
        assertEquals("Complete job name: test", setup.lines.last().text)
        assertEquals("Run actions/checkout@v4", parsed.sections[1].lines.first().text)
        assertEquals(RunState.FAILURE, parsed.sections[2].state)
        assertEquals("Process completed with exit code 1.", parsed.sections[2].lines.last().text)
        assertEquals(19, parsed.lineCount)
    }

    @Test fun groupsCollectTheirLines() {
        val parsed = LogParser.parse(log, steps)
        val group = parsed.sections[0].blocks[1] as LogBlock.Group
        assertEquals("Operating System", group.header.text)
        assertEquals(listOf("Ubuntu", "24.04.1"), group.lines.map { it.text })
        assertTrue(parsed.sections[0].blocks[2] is LogBlock.Line)
        // endgroup lines are hidden but still counted
        assertEquals(6, (parsed.sections[0].blocks[2] as LogBlock.Line).line.number)
    }

    @Test fun withoutStepsTheLogIsOneSection() {
        val parsed = LogParser.parse(log)
        assertEquals(1, parsed.sections.size)
        assertNull(parsed.sections.single().name)
        assertTrue(!LogRows.hasSections(parsed))
    }

    @Test fun ansiColoursAreRemovedFromTheTextAndKeptAsSpans() {
        val parsed = LogParser.parse(log, steps)
        val failed = parsed.allLines.first { it.text.startsWith("FAILED") }
        assertEquals("FAILED SvgTest > rendersViewBox()", failed.text)
        val span = failed.spans.single()
        assertEquals(0, span.start)
        assertEquals(6, span.end)
        assertEquals(AnsiColor.Indexed(1), span.foreground)
        assertTrue(span.bold)
    }

    @Test fun errorsAndSearchAndRows() {
        val parsed = LogParser.parse(log, steps)
        assertEquals(18, LogRows.firstError(parsed))
        assertEquals(setOf(2), LogRows.initiallyOpen(parsed))
        assertEquals(listOf(13, 14), LogRows.search(parsed, "GRADLEW TEST"))
        val closed = LogRows.visible(parsed, emptySet(), emptySet())
        assertEquals(4, closed.size)
        val place = LogRows.places(parsed)[3]!!
        val open = LogRows.visible(parsed, setOf(place.section), setOfNotNull(place.group))
        assertTrue(LogRows.indexOf(open, 3) > 0)
    }

    @Test fun ansiCodes() {
        val text = Ansi.parse("a\u001B[38;5;196mred\u001B[0m \u001B[38;2;1;2;3mrgb\u001B[39m \u001B[92;44mbright\u001B[m\u001B[K end")
        assertEquals("ared rgb bright end", text.text)
        assertEquals(AnsiColor.Indexed(196), text.spans[0].foreground)
        assertEquals(AnsiColor.Rgb(0x010203), text.spans[1].foreground)
        assertEquals(AnsiColor.Indexed(10), text.spans[2].foreground)
        assertEquals(AnsiColor.Indexed(4), text.spans[2].background)
        assertEquals(0xFF0000, Ansi.paletteRgb(196))
        assertEquals(0x080808, Ansi.paletteRgb(232))
    }

    @Test fun sharesTheEndInWholeLines() {
        val log = LogParser.parse("one\ntwo\nthree\n")
        assertEquals("one\ntwo\nthree" to false, LogRows.tail(log, 100))
        assertEquals("two\nthree" to true, LogRows.tail(log, 10))
        assertEquals("ee" to true, LogRows.tail(log, 2))
        assertEquals("" to false, LogRows.tail(LogParser.parse(""), 10))
    }

    @Test fun aSavedLogIsWholeOrNotThere() {
        val dir = java.nio.file.Files.createTempDirectory("logs").toFile()
        val file = java.io.File(dir, "a/1.log")
        assertNull(ActionsData.savedLog(file, 10))
        ActionsData.saveLog(file, JobLog("all of it", false, null), 10)
        assertEquals(JobLog("all of it", false, null), ActionsData.savedLog(file, 1000))
        ActionsData.saveLog(file, JobLog("the start", true, null), 10)
        assertEquals(JobLog("the start", true, null), ActionsData.savedLog(file, 10))
        // a higher limit shows more, so load again
        assertNull(ActionsData.savedLog(file, 20))
        assertEquals(setOf("1.log", "1.log.cut"), file.parentFile.list()!!.toSet())
        dir.deleteRecursively()
    }

    @Test fun aStepLeadsToItsPartOfTheLog() {
        val parsed = LogParser.parse(log, steps)
        val section = LogRows.sectionOf(parsed, 4)!!
        assertEquals("Run ./gradlew test", parsed.sections.first { it.id == section }.name)
        assertNull(LogRows.sectionOf(parsed, 3))
        assertEquals(section, (LogRows.visible(parsed, emptySet(), emptySet())[LogRows.indexOfSection(LogRows.visible(parsed, emptySet(), emptySet()), section)] as LogRow.Section).section.id)
    }

    @Test fun pickedLinesAreTheOnesOnScreen() {
        val parsed = LogParser.parse(log, steps)
        val rows = LogRows.visible(parsed, setOf(0), emptySet())
        // the group is closed, its lines stay out
        val lines = LogRows.picked(rows, 6, 1)
        assertEquals("Current runner version: '2.321.0'", lines.first().text)
        assertEquals("Complete job name: test", lines.last().text)
        assertTrue(lines.none { it.text == "Ubuntu" })
        assertTrue(lines.any { it.text == "Operating System" })
    }

    @Test fun theErrorOfTheFailedStepComesFirst() {
        val noisy = log.replace("git version 2.47.1", "##[error]only a complaint")
        assertEquals(18, LogRows.firstError(LogParser.parse(noisy, steps)))
        assertEquals(12, LogRows.firstError(LogParser.parse(noisy)))
    }
}
