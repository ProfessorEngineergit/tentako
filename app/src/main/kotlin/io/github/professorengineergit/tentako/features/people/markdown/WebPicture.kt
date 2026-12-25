package io.github.professorengineergit.tentako.features.people.markdown

import android.view.ViewGroup
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.LruCache
import android.view.MotionEvent
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.data.AppGraph
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** who may move: a browser view costs memory, so only a few run at once and the others show how they last looked */
class Stage<K : Any>(val places: Int) {
    private val waiting = LinkedHashMap<K, Boolean>()
    var live by mutableStateOf<Set<K>>(emptySet())
        private set

    /** [seen] = there is already a picture of it to show meanwhile */
    fun enter(key: K, seen: Boolean) { waiting[key] = seen; update() }
    fun leave(key: K) { waiting.remove(key); update() }
    /** it has been drawn once and can make room for one that has not */
    fun seen(key: K) { if (key in waiting) { waiting[key] = true; update() } }

    private fun update() {
        val fresh = waiting.filterValues { !it }.keys
        val next = LinkedHashSet<K>()
        // whoever is drawing its first picture finishes it
        next += live.filter { it in fresh }
        for (k in fresh) if (next.size < places) next += k
        for (k in waiting.keys) if (next.size < places) next += k
        if (next != live) live = next
    }
}

/** how browser pictures last looked, in memory and on disk: the next visit does not start with a hole */
private object Stills {
    private const val FILES = 80
    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 10).coerceAtMost(48L shl 20).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    operator fun get(key: String): Bitmap? = memory.get(key)

    private fun file(context: Context, key: String) = File(File(context.cacheDir, "stills"), java.util.UUID.nameUUIDFromBytes(key.toByteArray()).toString())

    suspend fun load(context: Context, key: String): Bitmap? = memory.get(key) ?: withContext(Dispatchers.IO) {
        val file = file(context, key)
        if (!file.exists()) return@withContext null
        runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull()?.also { file.setLastModified(System.currentTimeMillis()); memory.put(key, it) }
    }

    fun put(context: Context, key: String, bitmap: Bitmap) {
        memory.put(key, bitmap)
        AppGraph.scope.launch(Dispatchers.IO) {
            runCatching {
                val file = file(context, key).also { it.parentFile?.mkdirs() }
                val part = File(file.path + ".part")
                part.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                part.renameTo(file)
                file.parentFile?.listFiles()?.sortedByDescending { it.lastModified() }?.drop(FILES)?.forEach { it.delete() }
            }
        }
    }
}

/** draws pictures that are about to come into view, one after the other, behind everything else on the screen */
private object Booth {
    private val free = Mutex()

    suspend fun draw(root: ViewGroup, text: String, size: IntSize): Bitmap? = free.withLock {
        val drawn = CompletableDeferred<Boolean>()
        val view = try {
            SvgView(root.context, onPainted = { drawn.complete(true) }, onGone = { drawn.complete(false) })
        } catch (_: Throwable) {
            Web.missing = true
            return@withLock null
        }
        try {
            // not 0: a view that is never drawn never gets ready
            view.alpha = 0.01f
            root.addView(view, 0, ViewGroup.LayoutParams(size.width, size.height))
            view.show(text)
            if (withTimeoutOrNull(4000) { drawn.await() } != true) return@withLock null
            // most fade in first
            delay(900)
            view.still()
        } finally {
            root.removeView(view)
            view.close()
        }
    }
}

private object Web {
    /** no browser on this phone, or it could not start: do not try again and again */
    @Volatile var missing = false

    private var stage: Stage<Any>? = null
    fun stage(context: Context): Stage<Any> = stage ?: Stage<Any>(
        if ((context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true) 1 else 3,
    ).also { stage = it }
}

/**
 * An SVG with animations, styles or HTML inside, drawn by the system's browser view. It is content from strangers, so the
 * page holds only an `<img>`: no scripts, no network, no files. Before the first frame [waiting] is shown, and [fallback]
 * (without what the native renderer can't do) where there is no browser.
 */
@Composable
fun WebPicture(picture: SvgPicture, fallback: Painter, modifier: Modifier = Modifier, waiting: @Composable () -> Unit = {}) {
    val text = picture.text ?: return
    val context = LocalContext.current
    val moves = picture.moves && LocalSettings.current.motion != MotionLevel.OFF
    var size by remember { mutableStateOf(IntSize.Zero) }
    var inView by remember { mutableStateOf(false) }
    var near by remember { mutableStateOf(false) }
    var settled by remember { mutableStateOf(false) }
    var failed by remember(text) { mutableStateOf(false) }
    // pictures can follow the system's dark mode on their own
    val night = LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK
    val key = remember(text, size, night) { "${text.hashCode()}:${text.length}:${size.width}x${size.height}:$night" }
    var still by remember(key) { mutableStateOf(Stills[key]) }
    var looked by remember(key) { mutableStateOf(still != null) }
    LaunchedEffect(key) {
        if (looked || size == IntSize.Zero) return@LaunchedEffect
        still = Stills.load(context, key)
        looked = true
    }
    val stage = remember { Web.stage(context) }
    val me = remember { Any() }
    val window = LocalWindowInfo.current.containerSize.height

    // nothing starts while the list flies past
    LaunchedEffect(inView) {
        if (inView) delay(250)
        settled = inView
    }
    val root = LocalView.current.rootView.findViewById<ViewGroup>(android.R.id.content)
    val ahead = near && !inView && looked && still == null && !failed && !Web.missing && root != null && size.width in 1..4096 && size.height in 1..4096
    LaunchedEffect(ahead, key) {
        if (!ahead || root == null) return@LaunchedEffect
        delay(250)
        Booth.draw(root, text, size)?.let { Stills.put(context, key, it); still = it }
    }
    val wanted = settled && looked && !failed && !Web.missing && size.width > 0 && size.height > 0 && (moves || still == null)
    DisposableEffect(wanted, key) {
        if (wanted) stage.enter(me, still != null)
        onDispose { stage.leave(me) }
    }
    var painted by remember(key) { mutableStateOf(false) }
    val live = wanted && me in stage.live
    LaunchedEffect(live) { if (!live) painted = false }

    Box(
        modifier.onSizeChanged { size = it }.onGloballyPositioned { at ->
            // cut by whatever clips it, so a folded text counts as out of view
            val visible = at.boundsInWindow()
            inView = visible.width > 1f && visible.height > minOf(at.size.height * 0.1f, 40f)
            val top = at.positionInWindow().y
            near = top < window * 2.5f && top + at.size.height > -window * 1.5f
        },
    ) {
        val bitmap = still
        when {
            // the running one is see-through, a still behind it would show twice
            live && painted && moves -> Unit
            bitmap != null -> Image(remember(bitmap) { bitmap.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            failed || Web.missing -> Image(fallback, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            !painted -> waiting()
        }
        if (live) BrowserView(
            text, visible = painted && (moves || still == null),
            onPainted = { painted = true },
            onFailed = { failed = true },
            // moving pictures often start empty. An early one is there for whoever scrolls on at once
            stillAfter = if (picture.moves) listOf(300L, 900L, 1300L) else listOf(250L),
            onStill = { taken, last ->
                if (taken != null) { Stills.put(context, key, taken); still = taken }
                // drawn but nothing to see: the native renderer shows more than a hole
                else if (last && still == null) failed = true
                if (last) stage.seen(me)
            },
        )
    }
}

@Composable
private fun BrowserView(text: String, visible: Boolean, onPainted: () -> Unit, onFailed: () -> Unit, stillAfter: List<Long>, onStill: (Bitmap?, last: Boolean) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var view by remember { mutableStateOf<SvgView?>(null) }
    var ready by remember { mutableStateOf(false) }
    AndroidView(
        factory = { context ->
            try {
                SvgView(context, onPainted = { ready = true; onPainted() }, onGone = onFailed).also { it.show(text); view = it }
            } catch (_: Throwable) {
                // no browser installed, or it is just being updated
                Web.missing = true
                onFailed()
                View(context)
            }
        },
        // not 0: a view that is never drawn never gets ready
        modifier = Modifier.fillMaxSize().alpha(if (visible) 1f else 0.01f),
        onRelease = { (it as? SvgView)?.close(); view = null },
    )
    LaunchedEffect(ready) {
        if (!ready) {
            delay(8000)
            onFailed()
            return@LaunchedEffect
        }
        stillAfter.forEachIndexed { i, wait ->
            delay(wait)
            onStill(view?.still(), i == stillAfter.lastIndex)
        }
    }
    DisposableEffect(lifecycle, view) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) view?.onPause() else if (event == Lifecycle.Event.ON_START) view?.onResume()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

@SuppressLint("ViewConstructor")
private class SvgView(context: Context, private val onPainted: () -> Unit, private val onGone: () -> Unit) : WebView(context) {
    private var closed = false

    init {
        // without a fixed size the page believes it is 0 high and draws nothing
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if (android.os.Build.VERSION.SDK_INT >= 26) importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        settings.apply {
            javaScriptEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            blockNetworkLoads = true
            domStorageEnabled = false
            cacheMode = WebSettings.LOAD_CACHE_ONLY
            setGeolocationEnabled(false)
            setSupportZoom(false)
            textZoom = 100
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                if (request.url.scheme == "data" || request.url.scheme == "about") null
                else WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

            override fun onPageFinished(view: WebView, url: String?) {
                postVisualStateCallback(0, object : VisualStateCallback() {
                    override fun onComplete(requestId: Long) { if (!closed) onPainted() }
                })
            }

            // without an answer the system would end the whole app
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (!closed) onGone()
                return true
            }
        }
    }

    fun show(svg: String) = loadDataWithBaseURL(null, SvgText.page(svg), "text/html", "utf-8", null)

    /** how it looks now, null if that can't be told */
    fun still(): Bitmap? {
        if (closed || width <= 0 || height <= 0) return null
        return runCatching {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            draw(Canvas(bitmap).apply { translate(-scrollX.toFloat(), -scrollY.toFloat()) })
            bitmap.takeUnless { it.isEmpty() }
        }.getOrNull()
    }

    private fun Bitmap.isEmpty(): Boolean {
        val small = Bitmap.createScaledBitmap(this, 48, 48, true)
        val pixels = IntArray(48 * 48)
        small.getPixels(pixels, 0, 48, 0, 0, 48, 48)
        return pixels.none { it ushr 24 > 2 }
    }

    fun close() {
        closed = true
        stopLoading()
        destroy()
    }

    // taps and drags belong to the text around it
    override fun dispatchTouchEvent(event: MotionEvent) = false
    override fun dispatchHoverEvent(event: MotionEvent) = false
}
