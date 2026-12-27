package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.core.ContributionCalendar
import io.github.professorengineergit.tentako.core.ContributionDay
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** what GitHub counts for the squares, for one year or the last twelve months */
data class ContributionStats(
    val calendar: ContributionCalendar,
    val commits: Int, val pulls: Int, val issues: Int, val reviews: Int,
    /** only the number is known */
    val hidden: Int,
    val repositories: List<Repository>,
    val years: List<Int>,
) {
    data class Repository(val name: String, val commits: Int, val language: String?, val color: String?)
    data class Language(val name: String, val color: String?, val share: Float)

    private val days: List<Pair<LocalDate, Int>> = calendar.weeks.flatten().map { LocalDate.parse(it.date) to it.count }

    val activeDays: Int = days.count { it.second > 0 }
    val best: Pair<LocalDate, Int>? = days.maxByOrNull { it.second }?.takeIf { it.second > 0 }
    val longest: Int = days.fold(0 to 0) { (best, now), day -> (if (day.second > 0) now + 1 else 0).let { maxOf(best, it) to it } }.first
    /** today can still be empty */
    val current: Int = days.let { if (it.lastOrNull()?.second == 0) it.dropLast(1) else it }.takeLastWhile { it.second > 0 }.size

    /** the first month of the last twelve is mostly cut off, so it is left out */
    val months: List<Pair<YearMonth, Int>> = days.groupBy { YearMonth.from(it.first) }.map { (month, of) -> month to of.sumOf { it.second } }.takeLast(12)
    val weekdays: Map<DayOfWeek, Int> = DayOfWeek.entries.associateWith { day -> days.sumOf { if (it.first.dayOfWeek == day) it.second else 0 } }

    /** by commits, a repository counts for its main language */
    val languages: List<Language> = repositories.filter { it.language != null }.let { known ->
        val all = known.sumOf { it.commits }.coerceAtLeast(1)
        known.groupBy { it.language!! }.map { (name, of) -> Language(name, of.first().color, of.sumOf { it.commits } / all.toFloat()) }.sortedByDescending { it.share }
    }

    companion object {
        private const val FIELDS = "contributionYears restrictedContributionsCount totalCommitContributions totalPullRequestContributions totalIssueContributions " +
            "totalPullRequestReviewContributions contributionCalendar { totalContributions weeks { contributionDays { date contributionCount contributionLevel } } } " +
            "commitContributionsByRepository(maxRepositories: 100) { contributions { totalCount } repository { nameWithOwner primaryLanguage { name color } } }"
        private val LEVELS = listOf("NONE", "FIRST_QUARTILE", "SECOND_QUARTILE", "THIRD_QUARTILE", "FOURTH_QUARTILE")

        /** [login] null: you, [year] null: the last twelve months */
        suspend fun load(login: String?, year: Int?): Loaded<ContributionStats> {
            if (PeopleApi.demo) return Loaded(demo(login, year), System.currentTimeMillis(), null)
            val who = if (login == null) "user: viewer" else "user(login: \"${login.also { require(GitHubLinks.isLogin(it)) }}\")"
            val span = if (year == null) "" else "(from: \"$year-01-01T00:00:00Z\", to: \"$year-12-31T23:59:59Z\")"
            val page = AppGraph.api.query(
                "query { $who { login contributionsCollection$span { $FIELDS } } }", key = "stats:${login?.lowercase() ?: "@me"}:${year ?: "last"}", partial = true,
            )
            return Loaded(parse(page.value, LocalDate.now()) ?: throw GitHubException(404, "No contributions"), page.fetchedAt, page.stale)
        }

        /** days after [today] are not empty, they are not there yet */
        fun parse(body: String, today: LocalDate): ContributionStats? {
            val user = GitHubApi.decoder.decodeFromString<Answer>(body).data?.user ?: return null
            val all = user.all
            val weeks = all.calendar.weeks.map { week ->
                week.days.filter { LocalDate.parse(it.date) <= today }.map { ContributionDay(it.date, it.count, LEVELS.indexOf(it.level).coerceAtLeast(0)) }
            }.filter { it.isNotEmpty() }
            return ContributionStats(
                ContributionCalendar(user.login, all.calendar.total, weeks), all.commits, all.pulls, all.issues, all.reviews, all.hidden,
                all.repositories.mapNotNull { r -> r.repository?.let { Repository(it.name, r.contributions.count, it.language?.name, it.language?.color) } }.sortedByDescending { it.commits },
                all.years.sortedDescending(),
            )
        }

        internal fun demo(login: String?, year: Int?): ContributionStats {
            val now = LocalDate.now()
            val calendar = if (year == null) PeopleApi.demoContributions(login).let { c -> c.copy(weeks = c.weeks.map { w -> w.filter { LocalDate.parse(it.date) <= now } }.filter { it.isNotEmpty() }) } else {
                val random = Random(year + login.hashCode())
                val days = generateSequence(LocalDate.of(year, 1, 1)) { it.plusDays(1) }.takeWhile { it.year == year && it <= now }.map { day ->
                    val count = if (random.nextInt(10) < 4) 0 else random.nextInt(1, 14)
                    day to ContributionDay(day.toString(), count, if (count == 0) 0 else 1 + (count - 1) / 4)
                }.toList()
                val weeks = days.groupBy { (day) -> day.minusDays((day.dayOfWeek.value % 7).toLong()) }.values.map { week -> week.map { it.second } }
                ContributionCalendar(login ?: "demo", days.sumOf { it.second.count }, weeks)
            }
            val total = calendar.total
            val name = login ?: "you"
            return ContributionStats(
                calendar, total * 45 / 100, total * 25 / 100, total * 12 / 100, total * 18 / 100, 0,
                listOf(
                    Repository("$name/tidepool", total * 3 / 10, "Kotlin", "#A97BFF"), Repository("example/ink", total * 2 / 10, "TypeScript", "#3178C6"),
                    Repository("$name/kelp-notes", total / 10, "Rust", "#DEA584"), Repository("example/reef", total / 10, "Kotlin", "#A97BFF"),
                ),
                (now.year downTo now.year - 4).toList(),
            )
        }
    }

    @Serializable private data class Answer(val data: Data? = null)
    @Serializable private data class Data(val user: User? = null)
    @Serializable private data class User(val login: String, @SerialName("contributionsCollection") val all: All)
    @Serializable private data class All(
        @SerialName("contributionYears") val years: List<Int> = emptyList(),
        @SerialName("restrictedContributionsCount") val hidden: Int = 0,
        @SerialName("totalCommitContributions") val commits: Int = 0,
        @SerialName("totalPullRequestContributions") val pulls: Int = 0,
        @SerialName("totalIssueContributions") val issues: Int = 0,
        @SerialName("totalPullRequestReviewContributions") val reviews: Int = 0,
        @SerialName("contributionCalendar") val calendar: Calendar,
        @SerialName("commitContributionsByRepository") val repositories: List<ByRepository> = emptyList(),
    )
    @Serializable private data class Calendar(@SerialName("totalContributions") val total: Int, val weeks: List<Week>)
    @Serializable private data class Week(@SerialName("contributionDays") val days: List<Day>)
    @Serializable private data class Day(val date: String, @SerialName("contributionCount") val count: Int, @SerialName("contributionLevel") val level: String)
    @Serializable private data class ByRepository(val contributions: Count, val repository: Repo? = null)
    @Serializable private data class Count(@SerialName("totalCount") val count: Int)
    @Serializable private data class Repo(@SerialName("nameWithOwner") val name: String, @SerialName("primaryLanguage") val language: Lang? = null)
    @Serializable private data class Lang(val name: String, val color: String? = null)
}
