package io.github.professorengineergit.tentako.features.people.markdown

/** Inline TeX (`$x^2$`) as Unicode so it flows with the sentence and stays selectable. Display math: [MathBlock]. */
object MathText {
    private val symbols = mapOf(
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε", "varepsilon" to "ε",
        "zeta" to "ζ", "eta" to "η", "theta" to "θ", "vartheta" to "ϑ", "iota" to "ι", "kappa" to "κ",
        "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ", "pi" to "π", "rho" to "ρ", "sigma" to "σ",
        "tau" to "τ", "upsilon" to "υ", "phi" to "φ", "varphi" to "φ", "chi" to "χ", "psi" to "ψ", "omega" to "ω",
        "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ", "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ",
        "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
        "times" to "×", "cdot" to "·", "div" to "÷", "pm" to "±", "mp" to "∓", "leq" to "≤", "le" to "≤",
        "geq" to "≥", "ge" to "≥", "neq" to "≠", "ne" to "≠", "approx" to "≈", "equiv" to "≡", "sim" to "∼",
        "propto" to "∝", "infty" to "∞", "sum" to "∑", "prod" to "∏", "int" to "∫", "oint" to "∮",
        "partial" to "∂", "nabla" to "∇", "to" to "→", "rightarrow" to "→", "leftarrow" to "←",
        "Rightarrow" to "⇒", "Leftarrow" to "⇐", "leftrightarrow" to "↔", "Leftrightarrow" to "⇔", "implies" to "⇒",
        "iff" to "⇔", "mapsto" to "↦", "in" to "∈", "notin" to "∉", "ni" to "∋", "subset" to "⊂", "subseteq" to "⊆",
        "supset" to "⊃", "supseteq" to "⊇", "cup" to "∪", "cap" to "∩", "setminus" to "∖", "emptyset" to "∅",
        "varnothing" to "∅", "forall" to "∀", "exists" to "∃", "neg" to "¬", "lnot" to "¬", "land" to "∧",
        "wedge" to "∧", "lor" to "∨", "vee" to "∨", "oplus" to "⊕", "otimes" to "⊗", "circ" to "∘", "bullet" to "•",
        "ldots" to "…", "cdots" to "⋯", "dots" to "…", "vdots" to "⋮", "ddots" to "⋱", "prime" to "′",
        "degree" to "°", "angle" to "∠", "perp" to "⊥", "parallel" to "∥", "langle" to "⟨", "rangle" to "⟩",
        "lfloor" to "⌊", "rfloor" to "⌋", "lceil" to "⌈", "rceil" to "⌉", "hbar" to "ħ", "ell" to "ℓ",
        "Re" to "ℜ", "Im" to "ℑ", "aleph" to "ℵ", "sqrt" to "√", "star" to "⋆", "ast" to "∗", "mid" to "∣",
        "{" to "{", "}" to "}", "%" to "%", "$" to "$", "#" to "#", "&" to "&", "_" to "_", "|" to "‖",
        "," to " ", ";" to " ", ":" to " ", "!" to "", "quad" to "  ", "qquad" to "    ", " " to " ",
        "log" to "log", "ln" to "ln", "sin" to "sin", "cos" to "cos", "tan" to "tan", "exp" to "exp",
        "lim" to "lim", "max" to "max", "min" to "min", "det" to "det", "gcd" to "gcd", "mod" to "mod",
    )
    // spaced like TeX does
    private val spaced = setOf(
        "times", "cdot", "div", "pm", "mp", "leq", "le", "geq", "ge", "neq", "ne", "approx", "equiv", "sim", "propto",
        "to", "rightarrow", "leftarrow", "Rightarrow", "Leftarrow", "leftrightarrow", "Leftrightarrow", "implies", "iff",
        "mapsto", "in", "notin", "ni", "subset", "subseteq", "supset", "supseteq", "cup", "cap", "setminus", "land",
        "wedge", "lor", "vee", "oplus", "otimes", "mid",
    )
    private val bigOperators = setOf("sum", "prod", "int", "oint", "lim", "log", "ln", "sin", "cos", "tan", "exp", "max", "min", "det", "gcd")
    private val blackboard = mapOf('R' to "ℝ", 'N' to "ℕ", 'Z' to "ℤ", 'Q' to "ℚ", 'C' to "ℂ", 'P' to "ℙ", 'H' to "ℍ")
    private val sup: Map<Char, String> = "0123456789+-=()ni".zip("⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿⁱ").associate { it.first to it.second.toString() } + mapOf('a' to "ᵃ", 'b' to "ᵇ", 'c' to "ᶜ",
        'd' to "ᵈ", 'e' to "ᵉ", 'k' to "ᵏ", 'm' to "ᵐ", 'o' to "ᵒ", 'p' to "ᵖ", 't' to "ᵗ", 'x' to "ˣ", 'T' to "ᵀ")
    private val sub: Map<Char, String> = "0123456789+-=()aeoxhklmnpstij".zip("₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎ₐₑₒₓₕₖₗₘₙₚₛₜᵢⱼ").associate { it.first to it.second.toString() }

    fun toUnicode(tex: String): String {
        val out = StringBuilder()
        var i = 0
        val s = tex.trim()
        while (i < s.length) {
            val c = s[i]
            when {
                c == '\\' -> {
                    val start = i + 1
                    var end = start
                    while (end < s.length && s[end].isLetter()) end++
                    if (end == start && end < s.length) end++ // \, \{ ...
                    val name = s.substring(start, end)
                    i = end
                    // TeX eats the space after a command name
                    if (name.firstOrNull()?.isLetter() == true) while (i < s.length && s[i] == ' ') i++
                    when (name) {
                        "frac", "dfrac", "tfrac" -> {
                            val (a, afterA) = group(s, i)
                            val (b, afterB) = group(s, afterA)
                            out.append(wrap(toUnicode(a))).append('/').append(wrap(toUnicode(b)))
                            i = afterB
                        }
                        "sqrt" -> {
                            val (a, after) = group(s, i)
                            out.append('√').append(wrap(toUnicode(a)))
                            i = after
                        }
                        "mathbb" -> {
                            val (a, after) = group(s, i)
                            out.append(a.map { blackboard[it] ?: it.toString() }.joinToString(""))
                            i = after
                        }
                        "text", "mathrm", "mathbf", "mathit", "textbf", "textit", "operatorname", "mathcal", "boldsymbol", "vec", "bar", "hat", "overline" -> {
                            val (a, after) = group(s, i)
                            out.append(if (name.startsWith("text")) a else toUnicode(a))
                            if (name == "vec") out.append('⃗')
                            if (name == "hat") out.append('̂')
                            if (name == "bar" || name == "overline") out.append('̅')
                            i = after
                        }
                        "left", "right", "big", "Big", "bigg", "Bigg", "displaystyle", "limits" -> Unit
                        in spaced -> out.append(' ').append(symbols[name]).append(' ')
                        in bigOperators -> out.append(symbols[name]).append(' ')
                        else -> out.append(symbols[name] ?: name)
                    }
                }
                c == '^' || c == '_' -> {
                    val (a, after) = group(s, i + 1)
                    val inner = toUnicode(a)
                    val table = if (c == '^') sup else sub
                    val mapped = inner.map { ch -> table[ch] }
                    out.append(
                        if (mapped.all { it != null }) mapped.joinToString("")
                        else (if (c == '^') "^" else "_") + (if (inner.length > 1) "($inner)" else inner),
                    )
                    i = after
                }
                c == '{' || c == '}' -> i++
                c == '~' -> { out.append(' '); i++ }
                else -> { out.append(c); i++ }
            }
        }
        return out.toString().replace(Regex(" {2,}"), " ").trim()
    }

    private fun group(s: String, from: Int): Pair<String, Int> {
        var i = from
        while (i < s.length && s[i] == ' ') i++
        if (i >= s.length) return "" to i
        if (s[i] == '{') {
            var depth = 0
            for (j in i until s.length) {
                if (s[j] == '{') depth++
                if (s[j] == '}') depth--
                if (depth == 0) return s.substring(i + 1, j) to j + 1
            }
            return s.substring(i + 1) to s.length
        }
        if (s[i] == '\\') {
            var j = i + 1
            while (j < s.length && s[j].isLetter()) j++
            if (j == i + 1 && j < s.length) j++
            return s.substring(i, j) to j
        }
        return s[i].toString() to i + 1
    }

    private fun wrap(text: String) = if (text.length <= 1 || text.all { it.isLetterOrDigit() }) text else "($text)"
}
