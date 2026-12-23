package io.github.professorengineergit.tentako.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsJsonTest {
    private val sample: Map<String, Map<String, Any?>> = mapOf(
        "settings" to mapOf(
            "theme" to "DARK",
            "pureBlack" to true,
            "undoSeconds" to 10,
            "textScale" to 1.15f,
            "notifyReasons" to setOf("MENTION", "CI"),
        ),
        "issues" to mapOf("defaultList" to "ASSIGNED", "recent" to "a/b\nc/d"),
        "pulls_settings" to mapOf("tabWidth" to 4),
        "account" to mapOf("token" to "secret"),
    )

    @Test
    fun roundTripKeepsTypes() {
        val back = SettingsJson.decode(SettingsJson.encode(sample))
        val app = back.getValue("settings")
        assertEquals("DARK", app["theme"])
        assertEquals(true, app["pureBlack"])
        assertEquals(10, app["undoSeconds"])
        assertEquals(1.15f, app["textScale"])
        assertEquals(setOf("MENTION", "CI"), app["notifyReasons"])
        assertEquals(4, back.getValue("pulls_settings")["tabWidth"])
    }

    @Test
    fun leavesOutSecretsAndHistory() {
        val text = SettingsJson.encode(sample)
        assertFalse(text.contains("secret"))
        assertFalse(text.contains("token"))
        assertFalse(text.contains("a/b"))
        assertEquals(mapOf("defaultList" to "ASSIGNED"), SettingsJson.decode(text)["issues"])
    }

    @Test
    fun importIgnoresFilesAndKeysThatAreNotSettings() {
        val text = """
            {"format": "tentako-settings", "version": 1, "files": {
              "account": {"token": {"string": "stolen"}},
              "issues": {"recent": {"string": "x/y"}, "triageLabel": {"string": "triage"}},
              "settings": {"theme": {"string": "LIGHT"}, "odd": {"colour": "red"}, "bad": {"int": "five"}, "list": {"strings": [1, 2]}}
            }}
        """.trimIndent()
        val read = SettingsJson.decode(text)
        assertEquals(setOf("issues", "settings"), read.keys)
        assertEquals(mapOf("triageLabel" to "triage"), read["issues"])
        assertEquals(mapOf("theme" to "LIGHT"), read["settings"])
    }

    @Test
    fun valuesOfAnotherTypeOrOutOfRangeAreLeftOut() {
        val text = """
            {"format": "tentako-settings", "version": 1, "files": {
              "settings": {
                "undoSeconds": {"string": "5"}, "backgroundMinutes": {"long": 30}, "quietFrom": {"int": 99}, "textScale": {"int": 1},
                "pureBlack": {"string": "true"}, "theme": {"bool": true}, "tabs": {"strings": ["INBOX"]}, "notifyReasons": {"string": "CI"},
                "unknownSetting": {"int": 1}, "quietUntil": {"int": 6}
              },
              "repos_settings": {"fontSize": {"int": -3}},
              "pulls_settings": []
            }}
        """.trimIndent()
        assertEquals(mapOf("settings" to mapOf("quietUntil" to 6)), SettingsJson.decode(text))
    }

    @Test
    fun rejectsForeignFiles() {
        listOf("", "not json", "[]", """{"format": "other"}""", """{"format": "tentako-settings"}""",
            """{"format": "tentako-settings", "version": 99, "files": {}}""").forEach { text ->
            val failed = runCatching { SettingsJson.decode(text) }.exceptionOrNull()
            assertTrue("should reject: $text", failed is SettingsJson.BadFile)
        }
    }

    @Test
    fun outputIsStable() {
        assertEquals(SettingsJson.encode(sample), SettingsJson.encode(sample.toList().reversed().toMap()))
        assertTrue(SettingsJson.encode(sample).contains("\"format\": \"tentako-settings\""))
    }

    @Test
    fun motionFollowsTheSystem() {
        assertEquals(MotionLevel.FULL, effectiveMotion(MotionLevel.FULL, 1f))
        assertEquals(MotionLevel.REDUCED, effectiveMotion(MotionLevel.REDUCED, 0.5f))
        assertEquals(MotionLevel.OFF, effectiveMotion(MotionLevel.FULL, 0f))
    }

    @Test
    fun textScaleSnapsToSteps() {
        assertEquals(1f, snapTextScale(1.01f), 0.0001f)
        assertEquals(1.15f, snapTextScale(1.16f), 0.0001f)
        assertEquals(TEXT_SCALES.start, snapTextScale(0.2f), 0.0001f)
        assertEquals(TEXT_SCALES.endInclusive, snapTextScale(3f), 0.0001f)
    }
}
