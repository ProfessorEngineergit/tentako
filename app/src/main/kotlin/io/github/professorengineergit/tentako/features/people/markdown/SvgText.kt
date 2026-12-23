package io.github.professorengineergit.tentako.features.people.markdown

import java.util.Base64

/** what an SVG needs and how large it wants to be, read from its text */
object SvgText {
    /** larger ones are no pictures for a README any more */
    const val MAX_LENGTH = 6_000_000

    private val moving = Regex("<(?:\\w+:)?(?:animate|animateTransform|animateMotion|animateColor|set)[\\s/>]|@(?:-webkit-)?keyframes\\b")
    // parts the native renderer leaves out or draws wrongly. filters are not worth a browser: nearly every badge has one for a shadow
    private val modern = Regex(
        "<(?:\\w+:)?(?:foreignObject|textPath)[\\s/>]|\\bvar\\(\\s*--|\\bcalc\\(|@font-face|@import|@media|@supports|mix-blend-mode\\s*:\\s*(?!normal)\\w|(?:backdrop-filter|transform-box)\\s*:",
    )

    fun moves(svg: String): Boolean = moving.containsMatchIn(svg)

    /** true for pictures only a browser engine draws as they are meant */
    fun needsBrowser(svg: String): Boolean = moves(svg) || modern.containsMatchIn(svg) || nested(svg).any { moving.containsMatchIn(it) || modern.containsMatchIn(it) }

    /** entities made of entities can grow without end */
    fun hostile(svg: String): Boolean {
        if (svg.length > MAX_LENGTH) return true
        if ("<!ENTITY" !in svg) return false
        return entity.findAll(svg).any { '&' in it.value || '%' in it.value.substringBefore(it.groupValues[1]) }
    }

    private val entity = Regex("<!ENTITY[^\"'>]{0,200}([\"'])[^>]*>")
    private val root = Regex("<(?:\\w+:)?svg\\b(?:[^>\"']|\"[^\"]*\"|'[^']*')*+>")
    private val length = Regex("^\\s*\\+?([0-9]*\\.?[0-9]+(?:e[+-]?[0-9]+)?)\\s*(px|pt|pc|mm|cm|in|em|rem|ex)?\\s*$", RegexOption.IGNORE_CASE)

    private fun attr(tag: String, name: String): String? =
        Regex("\\s$name\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')").find(tag)?.let { (it.groups[1] ?: it.groups[2])?.value }

    private fun pixels(value: String?): Float? {
        val m = length.find(value ?: return null) ?: return null
        val factor = when (m.groupValues[2].lowercase()) { "pt" -> 96f / 72; "pc" -> 16f; "mm" -> 96f / 25.4f; "cm" -> 96f / 2.54f; "in" -> 96f; "em", "rem" -> 16f; "ex" -> 8f; else -> 1f }
        return m.groupValues[1].toFloatOrNull()?.times(factor)?.takeIf { it > 0f && it.isFinite() }
    }

    /** width and height in CSS pixels */
    fun size(svg: String): Pair<Float, Float> {
        val tag = root.find(svg)?.value ?: return 300f to 150f
        val box = attr(tag, "viewBox")?.trim()?.split(Regex("[\\s,]+"))?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 4 && it[2] > 0f && it[3] > 0f }
        val w = pixels(attr(tag, "width"))
        val h = pixels(attr(tag, "height"))
        val (width, height) = when {
            w != null && h != null -> w to h
            box == null -> (w ?: 300f) to (h ?: 150f)
            w != null -> w to w * box[3] / box[2]
            h != null -> h * box[2] / box[3] to h
            else -> box[2] to box[3]
        }
        val shrink = minOf(1f, 8000f / maxOf(width, height))
        return (width * shrink).coerceAtLeast(1f) to (height * shrink).coerceAtLeast(1f)
    }

    private val image = Regex("<image\\b(?:[^>\"']|\"[^\"]*\"|'[^']*')*+>(?:\\s*</image>)?")
    private val data = Regex("^data:image/svg\\+xml(?:;[\\w=.-]+)*?(;base64)?,", RegexOption.IGNORE_CASE)

    private fun decode(href: String): String? {
        val m = data.find(href.trim()) ?: return null
        val body = href.trim().substring(m.range.last + 1)
        return runCatching {
            if (m.groupValues[1].isNotEmpty()) String(Base64.getMimeDecoder().decode(body), Charsets.UTF_8)
            else java.net.URLDecoder.decode(body.replace("+", "%2B"), "UTF-8")
        }.getOrNull()?.takeIf { "<svg" in it }
    }

    private fun href(tag: String) = (attr(tag, "href") ?: attr(tag, "xlink:href"))?.replace("&quot;", "\"")?.replace("&amp;", "&")

    private fun nested(svg: String): List<String> =
        if ("data:image/svg" !in svg) emptyList() else image.findAll(svg).mapNotNull { m -> href(m.value)?.let(::decode) }.toList()

    /** the native renderer can't open an SVG inside an `<image>`, as badges use for their logo. A nested `<svg>` is the same */
    fun flatten(svg: String): String {
        if ("data:image/svg" !in svg) return svg
        return image.replace(svg) { m ->
            val inner = href(m.value)?.let(::decode) ?: return@replace m.value
            val tag = root.find(inner) ?: return@replace m.value
            val (w, h) = size(inner)
            val place = listOf("x", "y", "width", "height", "opacity", "transform").mapNotNull { name -> attr(m.value, name)?.let { name to it } }.toMap()
            var open = Regex("\\s(?:x|y|width|height)\\s*=\\s*(?:\"[^\"]*\"|'[^']*')").replace(tag.value, "").removeSuffix(">")
            if (attr(tag.value, "viewBox") == null) open += " viewBox=\"0 0 $w $h\""
            open += listOf("x", "y", "width", "height").mapNotNull { n -> place[n]?.let { " $n=\"${it.replace("\"", "")}\"" } }.joinToString("")
            val group = listOf("opacity", "transform").mapNotNull { n -> place[n]?.let { " $n=\"${it.replace("\"", "")}\"" } }.joinToString("")
            val body = inner.substring(tag.range.last + 1)
            if ("</svg>" !in body) m.value else "<g$group>$open>" + body.substringBeforeLast("</svg>") + "</svg></g>"
        }
    }

    /** a page with nothing but the picture: as an `<img>` it can neither run scripts nor load anything */
    fun page(svg: String): String =
        "<!doctype html><html><head><meta charset=\"utf-8\"><meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; img-src data:; style-src 'unsafe-inline'\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>html,body{margin:0;height:100%;overflow:hidden;background:transparent}" +
            "img{display:block;width:100vw;height:100vh}</style></head><body><img alt=\"\" src=\"data:image/svg+xml;base64," +
            Base64.getEncoder().encodeToString(svg.toByteArray()) + "\"></body></html>"
}

/** size of a picture on the screen, in dp. [natural] = its own size, null as long as nobody knows */
internal fun pictureSize(natural: Pair<Float, Float>?, wish: InlineSize, maxWidth: Float, maxHeight: Float): Pair<Float, Float>? {
    val ratio = natural?.let { (w, h) -> if (w > 0 && h > 0) w / h else null }
    val asked = wish.share?.let { it * maxWidth } ?: wish.width?.toFloat()
    val height = wish.height?.toFloat()
    val (w, h) = when {
        ratio == null -> (asked ?: return null) to (height ?: return null)
        asked != null && height != null -> minOf(asked, height * ratio).let { it to it / ratio }
        asked != null -> asked to asked / ratio
        height != null -> height * ratio to height
        else -> natural
    }
    if (w <= 0f || h <= 0f || !w.isFinite() || !h.isFinite()) return null
    val shrink = minOf(1f, maxWidth / w, maxHeight / h)
    return w * shrink to h * shrink
}
