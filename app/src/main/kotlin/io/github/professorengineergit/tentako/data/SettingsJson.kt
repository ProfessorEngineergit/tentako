package io.github.professorengineergit.tentako.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Portable settings file. No Android here, prefs I/O is in [SettingsBackup].
 *
 * Types kept, prefs tell Int/Long/Float apart:
 * `{"format": "tentako-settings", "version": 1, "files": {"settings": {"undoSeconds": {"int": 5}}}}`.
 */
object SettingsJson {
    const val FORMAT = "tentako-settings"
    const val VERSION = 1

    // not settings, but only on this phone. Keys are accounts and threads, so there is no list of them
    const val PINS = "pins"
    const val SNOOZES = "snoozes"

    /** pref files with settings; keys listed are history, not choices */
    val FILES: Map<String, Set<String>> = mapOf(
        "settings" to emptySet(),
        "issues" to setOf("recent"),
        "pulls_settings" to emptySet(),
        "actions_settings" to emptySet(),
        "repos_settings" to emptySet(),
        "people_settings" to emptySet(),
        "saved_replies" to emptySet(),
        "release_watch" to emptySet(),
        PINS to emptySet(),
        SNOOZES to emptySet(),
    )

    /** what a setting may hold. A value of another type would crash the screen, or the start, that reads it */
    private sealed interface Shape {
        data object Switch : Shape
        /** names of choices too, unknown ones fall back to the default when read */
        data object Words : Shape
        data object Several : Shape
        data class Whole(val range: IntRange) : Shape
        data class Part(val range: ClosedFloatingPointRange<Float>) : Shape
    }

    private fun switches(vararg keys: String) = keys.associateWith { Shape.Switch }
    private fun words(vararg keys: String) = keys.associateWith { Shape.Words }

    /** every setting the app writes. A test fails when one is missing here */
    private val SHAPES: Map<String, Map<String, Shape>> = mapOf(
        "settings" to switches(
            "simple", "pureBlack", "showRead", "openMarksRead", "combinedInbox", "linksInApp", "toTop", "copilot", "translate", "reasonsV2", "reasonsV3",
            "notifyOwnRepos", "quietBots", "onlyUnmetered", "haptics", "winterNewYear", "confirmBulk", "confirmSend", "appLock",
        ) + words(
            "theme", "palette", "density", "dates", "startTab", "layout", "tabs", "tabLabels", "grouping", "swipeRight", "swipeLeft",
            "images", "preload", "web", "translateWith", "translateInto", "corners", "motion", "winterAmount", "winterSeason", "accent",
        ) + mapOf(
            "undoSeconds" to Shape.Whole(0..60),
            "backgroundMinutes" to Shape.Whole(0..24 * 60),
            "quietFrom" to Shape.Whole(0..23),
            "quietUntil" to Shape.Whole(0..23),
            "quietLength" to Shape.Whole(1..23),
            "notifyReasons" to Shape.Several,
            "winterEffects" to Shape.Several,
            "textScale" to Shape.Part(TEXT_SCALES),
            "swipeCrumble" to Shape.Part(0f..1f),
            "swipeBlend" to Shape.Part(0f..1f),
            "swipeReach" to Shape.Part(0f..1f),
            "swipeSway" to Shape.Part(0f..1f),
        ),
        "issues" to switches("triageUnlabeled", "triageUnassigned", "recentEvents", "minorEvents", "hideBots") +
            words("defaultList", "triageLabel", "swipeRight", "swipeLeft", "snippets"),
        "pulls_settings" to switches("wrap", "deleteBranch", "showWhitespace", "syncViewed", "hideViewed") + words("diffMode", "mergeMethod") +
            mapOf("fontSize" to Shape.Whole(6..40), "tabWidth" to Shape.Whole(1..16)),
        "actions_settings" to switches("wrapLines", "timestamps", "confirmRerun") +
            mapOf("logFontSize" to Shape.Whole(6..40), "autoRefreshSeconds" to Shape.Whole(0..3600), "maxLogMegabytes" to Shape.Whole(1..64)),
        "repos_settings" to switches("wrap", "lineNumbers", "highlight", "keepHistory", "sectionBar", "doubleTapUp", "arrowLeavesCode", "starHideForks", "starHideArchived", "ownHideForks", "ownHideArchived") +
            words("theme", "defaultScope", "starSort", "ownSort", "ownAffiliation") +
            mapOf("fontSize" to Shape.Whole(8..28), "tabWidth" to Shape.Whole(1..8), "folded" to Shape.Several),
        "people_settings" to switches("mermaid", "math", "diagramsOnTap", "smartText", "showContributions", "showProfileReadme", "feedPreReleases", "feedFinds", "wrapCode") + words("feedView", "feedFilter"),
        "saved_replies" to words("own"),
        "release_watch" to switches("preReleases") + words("starred") +
            mapOf("lists" to Shape.Several, "repos" to Shape.Several, "hours" to Shape.Whole(1..168)),
    )

    /** safe to write for this setting */
    fun fits(file: String, key: String, value: Any): Boolean = if (file == PINS || file == SNOOZES) value is String else when (val shape = SHAPES[file]?.get(key)) {
        null -> false
        Shape.Switch -> value is Boolean
        Shape.Words -> value is String
        Shape.Several -> value is Set<*> && value.all { it is String }
        is Shape.Whole -> value is Int && value in shape.range
        is Shape.Part -> value is Float && value in shape.range
    }

    class BadFile(message: String) : Exception(message)

    private val json = Json { prettyPrint = true }

    /** settings only, with value types prefs can hold */
    fun select(files: Map<String, Map<String, Any?>>, allowed: Map<String, Set<String>> = FILES): Map<String, Map<String, Any>> =
        files.filterKeys { it in allowed }.mapValues { (file, values) ->
            val skip = allowed.getValue(file)
            values.filter { (key, value) -> key !in skip && value != null && typeOf(value) != null }.mapValues { it.value!! }
        }.filterValues { it.isNotEmpty() }

    fun encode(files: Map<String, Map<String, Any?>>, allowed: Map<String, Set<String>> = FILES): String {
        val chosen = select(files, allowed)
        val root = buildJsonObject {
            put("format", FORMAT)
            put("version", VERSION)
            put("files", JsonObject(chosen.toSortedMap().mapValues { (_, values) ->
                JsonObject(values.toSortedMap().mapValues { (_, value) -> wrap(value) })
            }))
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    /** skips unknown files and keys and values that don't fit; throws [BadFile] for a foreign file */
    fun decode(text: String, allowed: Map<String, Set<String>> = FILES): Map<String, Map<String, Any>> {
        val root = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: throw BadFile("not JSON")
        if ((root["format"] as? JsonPrimitive)?.contentOrNull != FORMAT) throw BadFile("not a settings file")
        val version = (root["version"] as? JsonPrimitive)?.intOrNull ?: throw BadFile("no version")
        if (version > VERSION) throw BadFile("newer version $version")
        val files = root["files"] as? JsonObject ?: throw BadFile("no files")
        val read = files.mapValues { (file, values) ->
            (values as? JsonObject)?.mapNotNull { (key, value) -> unwrap(value)?.takeIf { fits(file, key, it) }?.let { key to it } }?.toMap().orEmpty()
        }
        return select(read, allowed)
    }

    private fun typeOf(value: Any): String? = when (value) {
        is Boolean -> "bool"
        is Int -> "int"
        is Long -> "long"
        is Float -> "float"
        is String -> "string"
        is Set<*> -> if (value.all { it is String }) "strings" else null
        else -> null
    }

    private fun wrap(value: Any): JsonObject = buildJsonObject {
        when (value) {
            is Boolean -> put("bool", value)
            is Int -> put("int", value)
            is Long -> put("long", value)
            is Float -> put("float", value)
            is String -> put("string", value)
            is Set<*> -> put("strings", JsonArray(value.map { JsonPrimitive(it as String) }.sortedBy { it.content }))
        }
    }

    private fun unwrap(element: Any): Any? {
        val single = (element as? JsonObject)?.entries?.singleOrNull() ?: return null
        val (type, value) = single
        val primitive = value as? JsonPrimitive
        return when (type) {
            "bool" -> primitive?.booleanOrNull
            "int" -> primitive?.intOrNull
            "long" -> primitive?.longOrNull
            "float" -> primitive?.floatOrNull
            "string" -> primitive?.takeIf { it.isString }?.content
            "strings" -> (value as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: return null }?.toSet()
            else -> null
        }
    }
}
