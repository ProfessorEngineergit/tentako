package io.github.professorengineergit.tentako.background

import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.widget.WidgetLinks
import io.github.professorengineergit.tentako.data.Updates
import io.github.professorengineergit.tentako.BuildConfig
import io.github.professorengineergit.tentako.data.plainText
import androidx.core.content.edit
import java.util.UUID
import io.github.professorengineergit.tentako.data.AppGraph

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import io.github.professorengineergit.tentako.MainActivity
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.CommentPreview
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.SubjectKind
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.data.Session

/** Thread id is the notification tag, so new activity replaces it and actions can cancel it. */
internal class Notifier(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun canPost(): Boolean {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return granted && manager.areNotificationsEnabled()
    }

    fun post(items: List<Notification>, silent: Boolean, previews: Map<String, CommentPreview> = emptyMap()) {
        if (items.isEmpty()) return
        ensureChannels()
        // oldest first so the newest ends up on top
        for (item in items.sortedBy { it.updatedAt }) show(item.id, build(item, silent, previews[item.id]))
    }

    /** [more]: further new ones that are only counted */
    fun postReleases(items: List<WatchedRelease>, account: String?, more: Int, silent: Boolean) {
        if (items.isEmpty()) return
        ensureChannels()
        for (r in items.sortedBy { it.publishedAt }) {
            val open = Intent(Intent.ACTION_VIEW, r.url.toUri())
                .setClass(context, MainActivity::class.java)
                .setPackage(context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .forAccount(context, account)
                .ours(context)
            val text = context.getString(if (r.pre) R.string.rel_text_pre else R.string.rel_text)
            val n = releaseBuilder(silent)
                .setContentTitle(ReleaseRules.title(r))
                .setContentText(if (r.name.isBlank() || r.name == r.tag) text else r.name)
                .setSubText(r.repo)
                .addExtras(owned(account))
                .setWhen(r.publishedAt)
                .setShowWhen(true)
                .setContentIntent(PendingIntent.getActivity(context, r.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .apply { if (updates(r.repo) && Updates.newer(r.tag, BuildConfig.VERSION_NAME)) addAction(0, context.getString(R.string.update_install), openUpdate()) }
                .build()
            show(r.id, n, RELEASE_ID)
        }
        val count = (manager.activeNotifications.filter { it.id == RELEASE_ID }.mapNotNull { it.tag } + items.map { it.id }).toSet().size + more
        if (count < 2) return
        val text = context.resources.getQuantityString(R.plurals.rel_summary, count, count)
        val summary = releaseBuilder(silent)
            .setContentTitle(text)
            .setStyle(NotificationCompat.InboxStyle().setSummaryText(text))
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setContentIntent(openApp())
            .build()
        show(null, summary, RELEASE_SUMMARY_ID)
    }

    private fun releaseBuilder(silent: Boolean) = NotificationCompat.Builder(context, RELEASE_CHANNEL)
        .setSmallIcon(R.drawable.ic_stat_tentako)
        .setColor(BRAND)
        .setGroup(RELEASE_GROUP)
        .setSilent(silent)
        .setAutoCancel(true)

    /** e.g. read in the app meanwhile. [accounts]: whose inbox [unread] is, the notifications of others stay. null = everyone's */
    fun keepOnly(unread: Set<String>, accounts: Collection<String>? = null) {
        val gone = shown().filter { it.id == THREAD_ID && it.tag !in unread && (accounts == null || accountOf(it).let { a -> a == null || a in accounts }) }
            .mapNotNull { it.tag }
        if (gone.isEmpty()) return
        gone.forEach(::cancel)
        updateSummary(silent = true, removed = gone)
    }

    fun test() {
        ensureChannels()
        val n = NotificationCompat.Builder(context, channelId(ReasonGroup.MENTIONS))
            .setSmallIcon(R.drawable.ic_stat_tentako)
            .setColor(BRAND)
            .setContentTitle(context.getString(R.string.bg_test_title))
            .setContentText(context.getString(R.string.bg_test_text))
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
        show(TEST, n, TEST_ID)
    }

    enum class ReplyState { SENDING, WAITING, SENT }

    /** takes the place of the thread's notification: on its way, then a short "sent" */
    fun reply(state: ReplyState, reply: Reply) {
        ensureChannels()
        val status = context.getString(
            when (state) {
                ReplyState.SENDING -> R.string.bg_reply_sending
                ReplyState.WAITING -> R.string.bg_reply_waiting
                ReplyState.SENT -> R.string.bg_replied
            },
        )
        val text = context.getString(R.string.bg_replied_text, reply.body)
        val n = NotificationCompat.Builder(context, channelId(ReasonGroup.WATCHING))
            .setSmallIcon(R.drawable.ic_stat_tentako)
            .setColor(BRAND)
            .setContentTitle(status)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSubText("${reply.repository} #${reply.number}")
            .setGroup(GROUP)
            .setSilent(true)
            .setAutoCancel(true)
            .addExtras(owned(reply.account))
            .setContentIntent(openThread(reply.account, reply.repository, reply.number, reply.pull))
            .apply { if (state == ReplyState.SENT) setTimeoutAfter(15_000) }
            .build()
        show(reply.threadId, n)
    }

    /** a refused reply, while the app isn't open to say so. [item] leads to its thread */
    fun replyFailed(title: String, reason: String, item: Outbox.Pending? = null) {
        ensureChannels()
        val n = NotificationCompat.Builder(context, channelId(ReasonGroup.MENTIONS))
            .setSmallIcon(R.drawable.ic_stat_tentako)
            .setColor(BRAND)
            .setContentTitle(context.getString(R.string.outbox_reply_failed))
            .setContentText("$title: $reason")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$title: $reason"))
            .setAutoCancel(true)
            .addExtras(owned(item?.account))
            .setContentIntent(
                if (item?.repository != null && item.number != null) openThread(item.account, item.repository, item.number, item.isPullRequest) else openApp(),
            )
            .build()
        show("reply-failed" + item?.let { ":" + it.id }.orEmpty(), n, REPLY_ID)
    }

    fun cancel(threadId: String) = manager.cancel(threadId, THREAD_ID)

    /** everything made for [account], null = for anyone. Notifications of older versions don't say whose they are and go too */
    fun cancelAll(account: String? = null) {
        val all = shown().filter { it.id != SUMMARY_ID && it.id != RELEASE_SUMMARY_ID && it.tag != TEST }
        val gone = if (account == null) all else all.filter { n -> accountOf(n).let { it == null || it == account } }
        gone.forEach { manager.cancel(it.tag, it.id) }
        val left = all - gone.toSet()
        // cancelling a summary can take its children with it, so only once they're gone
        if (left.none { it.id == THREAD_ID }) manager.cancel(SUMMARY_ID)
        else if (gone.any { it.id == THREAD_ID }) updateSummary(silent = true, removed = gone.mapNotNull { it.tag })
        if (left.none { it.id == RELEASE_ID }) manager.cancel(RELEASE_SUMMARY_ID)
    }

    /** Summary from two threads on. Post/cancel lag a bit, so the caller passes what just changed. */
    fun updateSummary(silent: Boolean, added: Collection<String> = emptyList(), removed: Collection<String> = emptyList()) {
        val count = (threadTags().toSet() - removed.toSet() + added).size
        // cancelling the summary can take its children with it, so only once they're gone
        if (count == 0) manager.cancel(SUMMARY_ID)
        if (count < 2) return
        ensureChannels()
        val text = context.resources.getQuantityString(R.plurals.bg_summary, count, count)
        val summary = NotificationCompat.Builder(context, channelId(ReasonGroup.WATCHING))
            .setSmallIcon(R.drawable.ic_stat_tentako)
            .setColor(BRAND)
            .setContentTitle(text)
            .setStyle(NotificationCompat.InboxStyle().setSummaryText(text))
            .setGroup(GROUP)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setSilent(silent)
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
        show(null, summary, SUMMARY_ID)
    }

    private fun show(tag: String?, notification: android.app.Notification, id: Int = THREAD_ID) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        // permission can be revoked in between
        runCatching { manager.notify(tag, id, notification) }
    }

    private fun build(item: Notification, silent: Boolean, preview: CommentPreview?): android.app.Notification {
        // always written down, the active account may be another one when it is tapped
        val owner = item.account ?: AppGraph.session.account
        val group = NotificationRules.group(item, owner?.let(Session::loginOf))
        val where = if (item.number != null) "${item.repository} #${item.number}" else item.repository
        val text = context.getString(R.string.bg_text, where, context.getString(reasonLabel(item.reason)))
        val open = Intent(Intent.ACTION_VIEW, NotificationRules.link(item, webOf(owner)).toUri())
            .setClass(context, MainActivity::class.java)
            .setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .forAccount(context, owner)
            .ours(context, item.id)
        val tap = PendingIntent.getActivity(context, item.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val said = preview?.let { plainText(it.body) }?.takeIf { it.isNotEmpty() }
        val builder = NotificationCompat.Builder(context, channelId(group))
            .setSmallIcon(R.drawable.ic_stat_tentako)
            .setColor(BRAND)
            .setContentTitle(Emoji.replace(item.title))
            .setContentText(if (said != null) "${preview.author}: $said" else text)
            .setSubText(where)
            .addExtras(owned(owner))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(if (said != null) "${preview.author}: $said" else text)
                    .setSummaryText(context.getString(reasonLabel(item.reason))),
            )
            .setWhen(item.updatedAt)
            .setShowWhen(true)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setPriority(if (group.important) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setGroup(GROUP)
            .setSilent(silent)
            .setAutoCancel(true)
            .setContentIntent(tap)
        if (item.kind == SubjectKind.RELEASE && updates(item.repository)) builder.addAction(0, context.getString(R.string.update_install), openUpdate())
        if (NotificationRules.canReply(item)) builder.addAction(replyAction(item, owner))
        builder.addAction(0, context.getString(R.string.bg_action_done), action(NotificationActions.DONE, item.id, owner, item.updatedAt))
        builder.addAction(0, context.getString(R.string.bg_action_read), action(NotificationActions.READ, item.id, owner, item.updatedAt))
        return builder.build()
    }

    /** inline reply from the shade, sent as a comment via the outbox */
    private fun replyAction(item: Notification, owner: String?): NotificationCompat.Action {
        val input = RemoteInput.Builder(NotificationActions.EXTRA_REPLY).setLabel(context.getString(R.string.bg_reply_hint)).build()
        val intent = Intent(context, NotificationActions::class.java)
            .setAction(NotificationActions.REPLY)
            .setData("tentako://reply/${item.id}".toUri())
            .putExtra(NotificationActions.EXTRA_THREAD, item.id)
            .putExtra(NotificationActions.EXTRA_REPOSITORY, item.repository)
            .putExtra(NotificationActions.EXTRA_NUMBER, item.number ?: 0)
            .putExtra(NotificationActions.EXTRA_PULL, item.kind == SubjectKind.PULL_REQUEST)
            .putExtra(NotificationActions.EXTRA_TITLE, item.title)
            .forAccount(context, owner)
        // mutable, the system adds the typed text
        val pending = PendingIntent.getBroadcast(context, ("r" + item.id).hashCode(), intent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Action.Builder(0, context.getString(R.string.bg_action_reply), pending)
            .addRemoteInput(input)
            .setAllowGeneratedReplies(false)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .build()
    }

    private fun action(name: String, threadId: String, account: String?, updatedAt: Long): PendingIntent {
        // distinct data per thread, otherwise the extras overwrite each other
        val intent = Intent(context, NotificationActions::class.java)
            .setAction(name)
            .setData("tentako://thread/$threadId".toUri())
            .putExtra(NotificationActions.EXTRA_THREAD, threadId)
            .putExtra(NotificationActions.EXTRA_UPDATED, updatedAt)
            .apply { account?.let { putExtra(EXTRA_ACCOUNT, it) } }
        return PendingIntent.getBroadcast(context, threadId.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun webOf(account: String?): String = account?.let(AppGraph.session::serverOf) ?: if (account == null) Hosts.web else Hosts.DOTCOM_WEB

    private fun openThread(account: String?, repository: String, number: Int, pull: Boolean): PendingIntent {
        val link = NotificationRules.link(webOf(account), repository, number, pull)
        val open = Intent(Intent.ACTION_VIEW, link.toUri())
            .setClass(context, MainActivity::class.java)
            .setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .forAccount(context, account)
            .ours(context)
        return PendingIntent.getActivity(context, "$account $link".hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun updates(repo: String): Boolean = Updates.ownRepo(repo) && Updates.supported(context)

    private fun openUpdate(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).setAction("update").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(WidgetLinks.EXTRA_SECTION, "update")
        return PendingIntent.getActivity(context, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun openApp(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun shown(): List<StatusBarNotification> = manager.activeNotifications.filter { it.packageName == context.packageName }

    private fun threadTags(): List<String> = shown().filter { it.id == THREAD_ID }.mapNotNull { it.tag }

    /** re-creating an existing channel only updates its name, cheap */
    private fun ensureChannels() {
        val channels = ReasonGroup.entries.map { group ->
            val importance = when {
                group.important -> NotificationManagerCompat.IMPORTANCE_HIGH
                group == ReasonGroup.WATCHING -> NotificationManagerCompat.IMPORTANCE_LOW
                else -> NotificationManagerCompat.IMPORTANCE_DEFAULT
            }
            NotificationChannelCompat.Builder(channelId(group), importance)
                .setName(context.getString(group.label))
                .build()
        }
        val releases = NotificationChannelCompat.Builder(RELEASE_CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(context.getString(R.string.rel_channel))
            .build()
        manager.createNotificationChannelsCompat(channels + releases)
    }

    private val ReasonGroup.important: Boolean get() = this == ReasonGroup.REVIEWS || this == ReasonGroup.MENTIONS

    private val ReasonGroup.label: Int get() = when (this) {
        ReasonGroup.REVIEWS -> R.string.bg_channel_reviews
        ReasonGroup.MENTIONS -> R.string.bg_channel_mentions
        ReasonGroup.ASSIGNED -> R.string.bg_channel_assigned
        ReasonGroup.CHECKS -> R.string.bg_channel_checks
        ReasonGroup.YOURS -> R.string.bg_channel_yours
        ReasonGroup.WATCHING -> R.string.bg_channel_watching
    }

    private fun reasonLabel(reason: Reason): Int = when (reason) {
        Reason.REVIEW_REQUESTED -> R.string.reason_review
        Reason.MENTION -> R.string.reason_mention
        Reason.ASSIGN -> R.string.reason_assign
        Reason.AUTHOR -> R.string.reason_author
        Reason.COMMENT -> R.string.reason_comment
        Reason.CI -> R.string.reason_ci
        Reason.SUBSCRIBED -> R.string.reason_subscribed
        Reason.OTHER -> R.string.reason_other
    }

    private fun channelId(group: ReasonGroup) = "threads_" + group.name.lowercase()

    companion object {
        /** goes into every notification made for one account, so it can leave with it */
        fun owned(account: String?): Bundle = Bundle().apply { account?.let { putString(EXTRA_ACCOUNT, it) } }

        private fun accountOf(n: StatusBarNotification): String? = n.notification.extras?.getString(EXTRA_ACCOUNT)

        const val RELEASE_CHANNEL = "releases"
        private const val RELEASE_GROUP = "releases"
        private const val RELEASE_ID = 3
        private const val RELEASE_SUMMARY_ID = 4
        private const val GROUP = "threads"
        private const val THREAD_ID = 1
        private const val SUMMARY_ID = 2
        private const val REPLY_ID = 5
        private const val TEST_ID = 6
        private const val TEST = "test"
        private const val BRAND = 0xFF4B3FBF.toInt()
    }
}

/** key of the account a notification was made for. Acting on it is always done as that account */
const val EXTRA_ACCOUNT = "io.github.professorengineergit.tentako.extra.ACCOUNT"

private const val EXTRA_OWN = "io.github.professorengineergit.tentako.extra.OWN"
private const val EXTRA_THREAD = "io.github.professorengineergit.tentako.extra.THREAD"

/** any app can start us with an extra, so ours carry a word only we know */
private fun ownWord(context: Context): String {
    val prefs = context.getSharedPreferences("intents", Context.MODE_PRIVATE)
    return prefs.getString("own", null) ?: UUID.randomUUID().toString().also { prefs.edit { putString("own", it) } }
}

/** opens with [account] active */
fun Intent.forAccount(context: Context, account: String?): Intent =
    if (account == null) this else putExtra(EXTRA_ACCOUNT, account).putExtra(EXTRA_OWN, ownWord(context))

/** opens here whatever the setting for links says. [thread]: the notification behind it, opening it counts as reading */
fun Intent.ours(context: Context, thread: String? = null): Intent =
    putExtra(EXTRA_OWN, ownWord(context)).apply { thread?.let { putExtra(EXTRA_THREAD, it) } }

fun Intent.isOurs(context: Context): Boolean = getStringExtra(EXTRA_OWN) == ownWord(context)

/** null when it is not from us */
fun Intent.ownThread(context: Context): String? =
    getStringExtra(EXTRA_THREAD)?.takeIf { id -> isOurs(context) && id.isNotEmpty() && id.all(Char::isDigit) }

/** null when it is not from us */
fun Intent.ownAccount(context: Context): String? = getStringExtra(EXTRA_ACCOUNT)?.takeIf { isOurs(context) }
