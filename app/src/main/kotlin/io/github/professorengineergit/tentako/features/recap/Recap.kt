package io.github.professorengineergit.tentako.features.recap

import java.util.Locale
import android.os.LocaleList
import android.content.res.Configuration
import android.content.Context
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import io.github.professorengineergit.tentako.R
import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

data class RecapDay(val date: LocalDate, val count: Int, val level: Int)
data class RecapLanguage(val name: String, val color: Int, val share: Float)
data class RecapRepo(val name: String, val commits: Int, val stars: Int)

data class Recap(
    val year: Int,
    val login: String,
    val avatar: String?,
    val total: Int,
    val commits: Int,
    val pulls: Int,
    val issues: Int,
    val reviews: Int,
    val repositories: Int,
    val days: List<RecapDay>,
    val languages: List<RecapLanguage>,
    /** public ones only, the video is made to be shown around */
    val repos: List<RecapRepo>,
    /** the first year on GitHub */
    val since: Int = year,
    /** false: made for somebody else, so it does not say "my" */
    val own: Boolean = true,
) {
    val best: RecapDay? = days.maxByOrNull { it.count }?.takeIf { it.count > 0 }
    val activeDays: Int = days.count { it.count > 0 }
    val streak: IntRange = longestStreak(days)
    /** without the names of repositories if somebody would rather not show them */
    fun shown(names: Boolean): Recap = if (names) this else copy(repos = emptyList())

    val streakDays: Int get() = if (streak.isEmpty()) 0 else streak.last - streak.first + 1
    val weekday: DayOfWeek? = days.groupBy { it.date.dayOfWeek }.mapValues { (_, d) -> d.sumOf { it.count } }.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.key

    /** what was done, biggest first and nothing that is zero */
    val work: List<Pair<Int, Int>> = listOf(
        R.plurals.recap_commits to commits, R.plurals.recap_pulls to pulls, R.plurals.recap_issues to issues, R.plurals.recap_reviews to reviews,
    ).filter { it.second > 0 }.sortedBy { it.second }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private const val LANGUAGES = 3

        /** the year that is over, or nearly */
        fun year(today: LocalDate): Int = if (today.monthValue == 12) today.year else today.year - 1

        /** when the card shows above the profile */
        fun season(today: LocalDate): Boolean = today.monthValue == 12 && today.dayOfMonth >= 25 || today.monthValue == 1 && today.dayOfMonth <= 15

        /** what GitHub allows as a name, so nothing else gets into the query */
        fun login(text: String): String? = text.trim().removePrefix("https://github.com/").removePrefix("@").trimEnd('/').takeIf { LOGIN.matches(it) }
        private val LOGIN = Regex("[A-Za-z0-9](?:[A-Za-z0-9_-]{0,38})")

        /** [who] null: the account that asks */
        fun query(year: Int, who: String? = null) = "query { ${who?.let { "user(login: \"${requireNotNull(login(it))}\")" } ?: "viewer"} { login createdAt avatarUrl(size: 400) contributionsCollection(from: \"$year-01-01T00:00:00Z\", to: \"$year-12-31T23:59:59Z\") { " +
            "totalCommitContributions totalPullRequestContributions totalIssueContributions totalPullRequestReviewContributions totalRepositoriesWithContributedCommits " +
            "contributionCalendar { totalContributions weeks { contributionDays { date contributionCount contributionLevel } } } " +
            "commitContributionsByRepository(maxRepositories: 100) { contributions { totalCount } repository { nameWithOwner isPrivate stargazerCount primaryLanguage { name color } } } } } }"

        fun parse(body: String, year: Int): Recap? {
            val data = json.parseToJsonElement(body).at("data")
            val own = data.at("viewer") is JsonObject
            val viewer = data.at(if (own) "viewer" else "user") as? JsonObject ?: return null
            val all = viewer["contributionsCollection"] as? JsonObject ?: return null
            val calendar = all["contributionCalendar"]
            val days = calendar.list("weeks").flatMap { it.list("contributionDays") }.mapNotNull { d ->
                val date = d.text("date")?.let(LocalDate::parse) ?: return@mapNotNull null
                RecapDay(date, d.int("contributionCount"), LEVELS.indexOf(d.text("contributionLevel")).coerceAtLeast(0))
            }.filter { it.date.year == year }
            val repos = all.list("commitContributionsByRepository").map { r ->
                val repo = r.at("repository")
                Triple(repo, r.at("contributions").int("totalCount"), repo.at("primaryLanguage"))
            }
            return Recap(
                year, viewer.text("login") ?: return null, viewer.text("avatarUrl"), calendar.int("totalContributions"),
                all.int("totalCommitContributions"), all.int("totalPullRequestContributions"), all.int("totalIssueContributions"),
                all.int("totalPullRequestReviewContributions"), all.int("totalRepositoriesWithContributedCommits"), days,
                languages(repos.mapNotNull { (_, n, l) -> l.text("name")?.let { Triple(it, color(l.text("color")), n) } }),
                repos.filter { (r) -> (r.at("isPrivate") as? JsonPrimitive)?.booleanOrNull == false }
                    .mapNotNull { (r, n) -> r.text("nameWithOwner")?.let { RecapRepo(it, n, r.int("stargazerCount")) } }
                    .sortedByDescending { it.commits }.take(3),
                viewer.text("createdAt")?.take(4)?.toIntOrNull()?.coerceAtMost(year) ?: year, own,
            )
        }

        /** by commits, a repository counts for its main language */
        fun languages(commits: List<Triple<String, Int, Int>>): List<RecapLanguage> {
            val sum = commits.sumOf { it.third }.coerceAtLeast(1)
            return commits.groupBy { it.first }.map { (name, of) -> RecapLanguage(name, of.first().second, of.sumOf { it.third } / sum.toFloat()) }
                .filter { it.share > 0f }.sortedByDescending { it.share }.take(LANGUAGES)
        }

        fun longestStreak(days: List<RecapDay>): IntRange {
            var best = IntRange.EMPTY
            var start = 0
            days.forEachIndexed { i, day ->
                if (day.count == 0) start = i + 1
                else if (i - start >= best.last - best.first + if (best.isEmpty()) 0 else 1) best = start..i
            }
            return best
        }

        private val LEVELS = listOf("NONE", "FIRST_QUARTILE", "SECOND_QUARTILE", "THIRD_QUARTILE", "FOURTH_QUARTILE")
        private fun color(hex: String?): Int = hex?.removePrefix("#")?.toIntOrNull(16) ?: 0x8B949E
        private fun JsonElement?.at(vararg path: String): JsonElement? = path.fold(this) { e, k -> (e as? JsonObject)?.get(k) }
        private fun JsonElement?.text(key: String): String? = (at(key) as? JsonPrimitive)?.contentOrNull
        private fun JsonElement?.int(key: String): Int = (at(key) as? JsonPrimitive)?.intOrNull ?: 0
        private fun JsonElement?.list(key: String): List<JsonElement> = (at(key) as? JsonArray).orEmpty()
    }
}

enum class RecapLook(@StringRes val title: Int) { TILES(R.string.recap_look_tiles), SEA(R.string.recap_look_sea), SPACE(R.string.recap_look_space) }

/** cut so that the drop falls on the second scene. All are free to use with credit, which the video gives itself */
enum class RecapTrack(@StringRes val mood: Int, val title: String, val artist: String, val license: String, val source: String, @RawRes val file: Int, val bpm: Float) {
    ENTHUSIAST(R.string.recap_mood_happy, "Enthusiast", "Tours", "CC BY 3.0", "https://freemusicarchive.org/music/Tours/Enthusiast/Tours_-_Enthusiast/", R.raw.recap_enthusiast, 159.992f),
    NIGHT_OWL(R.string.recap_mood_calm, "Night Owl", "Broke For Free", "CC BY 3.0", "https://freemusicarchive.org/music/Broke_For_Free/Directionless_EP", R.raw.recap_night_owl, 129.006f),
    BORN_OF_THE_SKY(R.string.recap_mood_epic, "Born Of The Sky", "Scott Buckley", "CC BY 4.0", "https://www.scottbuckley.com.au/library/born-of-the-sky/", R.raw.recap_born_of_the_sky, 119.988f),
    PLACE_ON_FIRE(R.string.recap_mood_driving, "Place on Fire", "Creo", "CC BY 4.0", "https://freemusicarchive.org/music/Creo/single/Place_On_Fire/", R.raw.recap_place_on_fire, 140.193f),
    UNDERCLOCKED(R.string.recap_mood_arcade, "Underclocked", "Eric Skiff", "CC BY 4.0", "https://ericskiff.com/music/", R.raw.recap_underclocked, 119.054f);

    /** seconds */
    val bar: Float get() = 240f / bpm
    val length: Float get() = bar * BARS_PER_SCENE * RecapScene.entries.size + TAIL

    val credit: String get() = "\u201C$title\u201D by $artist, $license"

    /** the scene at [time] and how many bars it has been going */
    fun at(time: Float): Pair<RecapScene, Float> {
        val bars = (time / bar).coerceAtLeast(0f)
        val scene = (bars / BARS_PER_SCENE).toInt().coerceAtMost(RecapScene.entries.lastIndex)
        return RecapScene.entries[scene] to bars - scene * BARS_PER_SCENE
    }

    companion object {
        const val BARS_PER_SCENE = 4
        const val TAIL = 1f
    }
}

enum class RecapScene { OPENING, SKYLINE, LANGUAGES, YEAR, WORK, REPOS, FINALE }

/** what the video speaks, whatever the app is set to */
enum class RecapTongue(val tag: String, val label: String) {
    EN("en", "English"), DE("de", "Deutsch"), ZH("zh-CN", "\u7B80\u4F53\u4E2D\u6587");

    fun context(base: Context): Context =
        base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocales(LocaleList(Locale.forLanguageTag(tag))) })

    companion object {
        fun of(context: Context): RecapTongue = context.resources.configuration.locales[0].language.let { l -> entries.firstOrNull { it.tag.startsWith(l) } ?: EN }
    }
}
