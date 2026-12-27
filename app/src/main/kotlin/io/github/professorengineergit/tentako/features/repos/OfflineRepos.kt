package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.OfflineException
import io.github.professorengineergit.tentako.core.RateLimitException
import io.github.professorengineergit.tentako.core.Staleness
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Whole repositories kept on the device: GitHub's archive of one branch, read in place, never unpacked.
 * One folder per account, so signing out takes private code with it.
 */
class OfflineRepos(private val dir: File, private val account: () -> String?, private val clock: () -> Long = System::currentTimeMillis) {
    /** [about] is GitHub's description of the repository, for its page without a connection */
    @Serializable
    data class Saved(val repo: String, val ref: String, val commit: String, val files: Int, val bytes: Long, val savedAt: Long, val about: String? = null)

    /** bytes so far, GitHub doesn't say how many there will be */
    data class Loading(val bytes: Long = 0, val error: String? = null)

    data class Match(val path: String, val line: Int, val text: String)

    class NoRoom : IOException("Not enough free space")

    private val current = MutableStateFlow<List<Saved>>(emptyList())
    val saved: StateFlow<List<Saved>> = current.asStateFlow()

    private val downloads = MutableStateFlow<Map<String, Loading>>(emptyMap())
    val loading: StateFlow<Map<String, Loading>> = downloads.asStateFlow()

    // the last opened archive, reading a folder tree of a big one takes a moment
    private var open: Tree? = null

    /** cards of copies that are being removed, their files are still there */
    private val leaving = mutableSetOf<File>()

    init {
        reload()
    }

    private fun home(login: String?) = File(dir, (login ?: "none").filter { it.isLetterOrDigit() || it in "-._" }.trim('.').ifEmpty { "none" })
    private fun name(repo: String) = repo.lowercase().replace('/', '~')
    private fun archive(home: File, repo: String) = File(home, name(repo) + ".zip")
    private fun card(home: File, repo: String) = File(home, name(repo) + ".json")

    /** after an account switch */
    @Synchronized fun reload() {
        close()
        val home = home(account())
        current.value = home.listFiles { f -> f.extension == "json" && f !in leaving }.orEmpty()
            .mapNotNull { f -> runCatching { JSON.decodeFromString<Saved>(f.readText()) }.getOrNull() }
            .filter { archive(home, it.repo).exists() }
            .sortedBy { it.repo.lowercase() }
    }

    fun find(repo: String): Saved? = current.value.firstOrNull { it.repo.equals(repo, ignoreCase = true) }

    fun started(repo: String) = downloads.update { it + (repo to Loading()) }
    fun failed(repo: String, reason: String) = downloads.update { it + (repo to Loading(error = reason)) }
    fun dismiss(repo: String) = downloads.update { it - repo }

    /** the old copy stays until the new one is complete and readable */
    suspend fun store(login: String?, repo: String, ref: String, about: String?, source: InputStream) {
        require(GitHubLinks.isRepository(repo)) { "Not a repository: $repo" }
        val home = home(login).apply { mkdirs() }
        val part = File(home, name(repo) + ".part")
        val job = kotlin.coroutines.coroutineContext
        try {
            var total = 0L
            var shown = 0L
            part.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    job.ensureActive()
                    val n = source.read(buffer)
                    if (n < 0) break
                    if (total - shown > STEP || shown == 0L) {
                        if (home.usableSpace < RESERVE) throw NoRoom()
                        shown = total
                        downloads.update { it + (repo to Loading(total)) }
                    }
                    out.write(buffer, 0, n)
                    total += n
                }
            }
            val tree = Tree(part)
            val entry = Saved(repo, ref, tree.commit, tree.files, total, clock(), about)
            tree.close()
            synchronized(this) {
                close()
                if (!part.renameTo(archive(home, repo))) throw IOException("Could not store the archive")
                card(home, repo).writeText(JSON.encodeToString(entry))
                leaving -= card(home, repo)
                if (home == home(account())) reload()
            }
            downloads.update { it - repo }
        } catch (e: CancellationException) {
            downloads.update { it - repo }
            throw e
        } finally {
            part.delete()
        }
    }

    fun remove(repo: String) { hide(repo).finish() }

    /** gone from every list, the files only with [Removal.finish] */
    @Synchronized fun hide(repo: String): Removal {
        close()
        val home = home(account())
        leaving += card(home, repo)
        current.update { all -> all.filterNot { it.repo.equals(repo, ignoreCase = true) } }
        return Removal(card(home, repo), archive(home, repo))
    }

    /** only one of the two counts, and neither once the repository was saved again */
    inner class Removal internal constructor(private val card: File, private val archive: File) {
        fun finish() = synchronized(this@OfflineRepos) {
            if (leaving.remove(card)) { card.delete(); archive.delete() }
        }

        fun undo(): Boolean = synchronized(this@OfflineRepos) { leaving.remove(card).also { if (it) reload() } }
    }

    /** null = everyone's */
    @Synchronized fun clear(login: String?) {
        close()
        if (login == null) dir.deleteRecursively() else home(login).deleteRecursively()
        reload()
    }

    /** null if this branch is not saved or has no such path. [ref] is the branch or a commit */
    @Synchronized fun contents(repo: String, ref: String, path: String): Contents? {
        val tree = tree(repo, ref) ?: return null
        tree.folder(path)?.let { return Contents.Folder(it) }
        val size = tree.size(path) ?: return null
        val bytes = if (size <= INLINE) tree.read(path) else null
        return Contents.File(FileBlob(path.substringAfterLast('/'), path, size, bytes?.let(::blobSha).orEmpty(), bytes, null, null))
    }

    @Synchronized fun text(repo: String, ref: String, path: String): String? {
        val tree = tree(repo, ref) ?: return null
        if ((tree.size(path) ?: return null) > MAX_TEXT) return null
        return tree.read(path)?.decodeToString()
    }

    /** README of the root like GitHub picks it, .github and docs included */
    @Synchronized fun readme(repo: String): Pair<String, String>? {
        val saved = find(repo) ?: return null
        val tree = tree(repo, saved.ref) ?: return null
        val path = listOf(".github", "", "docs").firstNotNullOfOrNull { folder ->
            tree.folder(folder)?.filter { it.type == EntryType.FILE && README.matches(it.name) }?.minByOrNull { if (it.name.endsWith(".md", true)) 0 else 1 }?.path
        } ?: return null
        return path to (tree.read(path)?.decodeToString() ?: return null)
    }

    /** every file, for jumping to one by name */
    @Synchronized fun paths(repo: String): List<String> = find(repo)?.let { tree(repo, it.ref) }?.paths().orEmpty()

    /** plain text, ignoring case. Stops at [limit] matches */
    fun search(repo: String, words: String, limit: Int = 200, active: () -> Boolean = { true }): List<Match> {
        if (words.isBlank()) return emptyList()
        // an archive of its own, so typing doesn't hold up reading
        val file = synchronized(this) { find(repo)?.let { archive(home(account()), it.repo) } } ?: return emptyList()
        val found = ArrayList<Match>()
        Tree(file).use { tree ->
            for (path in tree.paths()) {
                if (!active() || found.size >= limit) break
                if ((tree.size(path) ?: 0) > INLINE) continue
                val bytes = tree.read(path) ?: continue
                if (isBinary(bytes)) continue
                bytes.decodeToString().lineSequence().forEachIndexed { i, line ->
                    if (found.size < limit && line.contains(words, ignoreCase = true)) found += Match(path, i + 1, line.trim().take(300))
                }
            }
        }
        return found
    }

    private fun tree(repo: String, ref: String): Tree? {
        val saved = find(repo) ?: return null
        val sameCommit = saved.commit.length >= 7 && (ref.startsWith(saved.commit) || (ref.length >= 7 && saved.commit.startsWith(ref)))
        if (ref != saved.ref && !sameCommit) return null
        val file = archive(home(account()), saved.repo)
        open?.takeIf { it.file == file }?.let { return it }
        close()
        return runCatching { Tree(file) }.getOrNull()?.also { open = it }
    }

    private fun close() {
        open?.close()
        open = null
    }

    /** GitHub puts everything into one folder "owner-name-commit" */
    private class Tree(val file: File) : AutoCloseable {
        private val zip = ZipFile(file)
        private val root: String
        private val sizes = LinkedHashMap<String, Long>()
        private val folders = HashMap<String, MutableMap<String, Entry>>()
        val commit: String
        val files get() = sizes.size

        init {
            try {
                val first = zip.entries().asSequence().firstOrNull()?.name ?: throw IOException("Empty archive")
                root = first.substringBefore('/') + "/"
                commit = root.dropLast(1).substringAfterLast('-').takeIf { RepoPaths.looksLikeSha(it) }.orEmpty()
                folders[""] = HashMap()
                zip.entries().asSequence().forEach { e ->
                    if (!e.name.startsWith(root)) return@forEach
                    val path = e.name.removePrefix(root).trimEnd('/')
                    if (path.isEmpty()) return@forEach
                    if (e.isDirectory) folder(path, make = true) else {
                        sizes[path] = e.size
                        folder(path.substringBeforeLast('/', ""), make = true)
                        folders.getValue(path.substringBeforeLast('/', "")).let { it[path] = Entry(path.substringAfterLast('/'), path, EntryType.FILE, e.size, "") }
                    }
                }
            } catch (e: Exception) {
                zip.close()
                throw e
            }
        }

        private fun folder(path: String, make: Boolean) {
            if (!make || path in folders) return
            folders[path] = HashMap()
            val up = path.substringBeforeLast('/', "")
            folder(up, make = true)
            folders.getValue(up)[path] = Entry(path.substringAfterLast('/'), path, EntryType.DIR, 0, "")
        }

        /** folders first, then by name, as GitHub lists them */
        fun folder(path: String): List<Entry>? = folders[path]?.values?.sortedWith(compareBy({ it.type != EntryType.DIR }, { it.name.lowercase() }))

        fun size(path: String): Long? = sizes[path]
        fun paths(): List<String> = sizes.keys.toList()
        fun read(path: String): ByteArray? = zip.getEntry(root + path)?.let { e -> zip.getInputStream(e).use { it.readBytes() } }
        override fun close() = zip.close()
    }

    companion object {
        /** GitHub's answer, or the [copy] on the device when GitHub can't be reached and nothing newer is saved */
        suspend fun <T> orCopy(copy: suspend () -> Pair<T, Long>?, load: suspend () -> Loaded<T>): Loaded<T> {
            val answer = try {
                load()
            } catch (e: IOException) {
                val why = when (e) {
                    is OfflineException -> Staleness.OFFLINE
                    is RateLimitException -> Staleness.RATE_LIMITED
                    else -> throw e
                }
                val (value, savedAt) = copy() ?: throw e
                return Loaded(value, savedAt, why)
            }
            if (answer.stale == null) return answer
            val (value, savedAt) = copy() ?: return answer
            return if (savedAt > answer.fetchedAt) Loaded(value, savedAt, answer.stale) else answer
        }

        /** above that the contents API leaves the bytes out too */
        const val INLINE = 1024L * 1024
        const val MAX_TEXT = 8L * 1024 * 1024

        /** left free on the device whatever is downloaded */
        const val RESERVE = 300L * 1024 * 1024
        private const val STEP = 512L * 1024
        private val README = Regex("readme(\\.(md|markdown|mdown|txt|rst|adoc|org))?", RegexOption.IGNORE_CASE)
        private val JSON = Json { ignoreUnknownKeys = true }

        /** git's own id of a file, an edit made offline is checked against it */
        fun blobSha(bytes: ByteArray): String {
            val sha = MessageDigest.getInstance("SHA-1")
            sha.update("blob ${bytes.size}\u0000".toByteArray())
            return sha.digest(bytes).joinToString("") { "%02x".format(it) }
        }

        private fun isBinary(bytes: ByteArray): Boolean = (0 until minOf(bytes.size, 8000)).any { bytes[it] == 0.toByte() }
    }
}
