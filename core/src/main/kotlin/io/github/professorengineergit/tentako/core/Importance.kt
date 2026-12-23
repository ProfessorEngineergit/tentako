package io.github.professorengineergit.tentako.core

// no android deps, testable
object Importance {
    enum class Tier { NEEDS_YOU, YOURS, REST }

    // no author in the notifications api, so go by title
    private val botTitles = listOf(
        Regex("^bump .+ from .+ to .+", RegexOption.IGNORE_CASE),
        Regex("^bump the .+ group", RegexOption.IGNORE_CASE),
        Regex("^(chore|build|fix|ci)(\\([^)]*deps[^)]*\\))?!?: (bump|update) ", RegexOption.IGNORE_CASE),
        Regex("^(chore|build|fix|ci)\\((deps|deps-dev)\\)", RegexOption.IGNORE_CASE),
        Regex("^update (dependency|module|plugin|actions/|github/codeql)", RegexOption.IGNORE_CASE),
        Regex("^update .+ to v?\\d", RegexOption.IGNORE_CASE),
        Regex("^lock file maintenance", RegexOption.IGNORE_CASE),
        Regex("^\\[snyk]", RegexOption.IGNORE_CASE),
        Regex("^\\[pre-commit\\.ci]", RegexOption.IGNORE_CASE),
        Regex("^configure renovate", RegexOption.IGNORE_CASE),
    )

    fun isBot(item: Notification): Boolean = item.kind == SubjectKind.PULL_REQUEST && botTitles.any { it.containsMatchIn(item.title) }

    fun ownRepo(item: Notification, login: String?): Boolean =
        login != null && item.repository.substringBefore('/').equals(item.account ?: login, ignoreCase = true)

    fun tier(item: Notification, login: String?): Tier = when {
        isBot(item) -> Tier.REST
        item.reason.needsYou -> Tier.NEEDS_YOU
        item.reason == Reason.AUTHOR || item.reason == Reason.COMMENT || item.reason == Reason.CI -> Tier.YOURS
        item.reason == Reason.SUBSCRIBED && ownRepo(item, login) -> Tier.YOURS
        else -> Tier.REST
    }
}
