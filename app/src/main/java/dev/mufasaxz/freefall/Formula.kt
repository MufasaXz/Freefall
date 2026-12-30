package dev.mufasaxz.freefall

import android.graphics.Path
import kotlin.math.max

/**
 * One line for the blackboard: words, and maths with real fractions, roots, powers and matrices. It
 * understands the everyday part of LaTeX, and anything it doesn’t know stays readable as plain text.
 */
internal sealed interface Formula {
    data class Text(val text: String) : Formula

    data object Space : Formula

    data class Row(val parts: List<Formula>) : Formula

    data class Fraction(val top: Formula, val bottom: Formula) : Formula

    data class Root(val body: Formula, val index: Formula?) : Formula

    /** [over] puts the limits above and below, as for a sum. */
    data class Script(val base: Formula, val up: Formula?, val down: Formula?, val over: Boolean = false) : Formula

    data class Matrix(val rows: List<List<Formula>>, val left: String, val right: String) : Formula

    /** A bar, an arrow or a hat above, or a line through what cancels. */
    data class Accent(val body: Formula, val kind: Kind) : Formula

    enum class Kind { BAR, ARROW, HAT, DOT, CANCEL, BOX }

    /** What the hand draws: a letter, or a stroke such as a fraction bar. */
    sealed interface Pen {
        val left: Float
        val right: Float
    }

    data class Glyph(val text: String, val x: Float, val y: Float, val size: Float, val width: Float) : Pen {
        override val left get() = x
        override val right get() = x + width
    }

    /** [tinted] ones are added in another chalk once the line is written. */
    class Stroke(val points: FloatArray, val tinted: Boolean = false) : Pen {
        override val left get() = points.filterIndexed { i, _ -> i % 2 == 0 }.min()
        override val right get() = points.filterIndexed { i, _ -> i % 2 == 0 }.max()

        fun path() = Path().apply {
            moveTo(points[0], points[1])
            for (i in 2 until points.size - 1 step 2) lineTo(points[i], points[i + 1])
        }
    }

    /** A laid out piece. [y] of its pens is measured from the baseline, downwards. */
    class Box(val pens: List<Pen>, val width: Float, val up: Float, val down: Float)

    /** Measures one letter or word at a size. */
    fun interface Ruler {
        fun width(text: String, size: Float): Float
    }

    companion object {
        private val symbols =
            """
            alpha α;beta β;gamma γ;delta δ;epsilon ε;varepsilon ε;zeta ζ;eta η;theta θ;vartheta θ;iota ι;kappa κ;lambda λ;mu μ;nu ν;xi ξ;pi π;rho ρ;sigma σ;tau τ;upsilon υ;phi φ;varphi φ;chi χ;psi ψ;omega ω
            Gamma Γ;Delta Δ;Theta Θ;Lambda Λ;Xi Ξ;Pi Π;Sigma Σ;Phi Φ;Psi Ψ;Omega Ω;hbar ℏ;ell ℓ;infty ∞;partial ∂;nabla ∇;degree °;circ °;angle ∠;triangle △;prime ′
            times ×;cdot ·;div ÷;pm ±;mp ∓;ast ∗;star ⋆;bullet •;le ≤;leq ≤;leqslant ≤;ge ≥;geq ≥;geqslant ≥;ne ≠;neq ≠;approx ≈;sim ∼;simeq ≃;equiv ≡;cong ≅;propto ∝;ll ≪;gg ≫;perp ⊥;parallel ∥
            to →;rightarrow →;longrightarrow →;leftarrow ←;leftrightarrow ↔;Rightarrow ⇒;implies ⇒;Leftarrow ⇐;Leftrightarrow ⇔;iff ⇔;rightleftharpoons ⇌;uparrow ↑;downarrow ↓;mapsto ↦
            in ∈;notin ∉;subset ⊂;subseteq ⊆;cup ∪;cap ∩;emptyset ∅;varnothing ∅;forall ∀;exists ∃;neg ¬;land ∧;lor ∨;wedge ∧;vee ∨;therefore ∴;because ∵;oplus ⊕;otimes ⊗;setminus \
            int ∫;iint ∬;iiint ∭;oint ∮;sum ∑;prod ∏;ldots …;cdots …;dots …;vdots ⋮;ddots ⋱;checkmark ✓;langle ⟨;rangle ⟩;lfloor ⌊;rfloor ⌋;lceil ⌈;rceil ⌉;vert |;lvert |;rvert |;mid |;Vert ‖;lbrace {;rbrace };colon :
            """.trim().split(';', '\n').map { it.trim() }.filter { ' ' in it }.associate { it.substringBefore(' ') to it.substringAfter(' ') }
        private val names = setOf("sin", "cos", "tan", "cot", "sec", "csc", "cosec", "arcsin", "arccos", "arctan", "sinh", "cosh", "tanh", "ln", "log", "exp", "lim", "max", "min", "det", "dim", "gcd", "arg", "mod", "deg", "sup", "inf", "ker")
        private val wide = setOf("sum", "prod", "lim", "max", "min", "sup", "inf")
        private val ups = "⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿⁱˣ".zip("0123456789+−=()nix").toMap()
        private val downs = "₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎ₙₓₐₑₒ".zip("0123456789+−=()nxaeo").toMap()

        fun parse(raw: String): Formula = runCatching { Reader(tidy(raw)).all() }.getOrElse { Text(raw) }

        /** Marks around the maths, and the raised digits of plain text, become the same few commands. */
        private fun tidy(raw: String): String {
            val text = raw.replace("\\\\(", "").replace(Regex("""\\[()\[\]]|\$+"""), "").replace("\\displaystyle", "").replace("\\limits", "")
            val out = StringBuilder()
            var i = 0
            while (i < text.length) {
                val map = if (text[i] in ups) ups else if (text[i] in downs) downs else null
                if (map == null) { out.append(text[i++]); continue }
                out.append(if (map === ups) "^{" else "_{")
                while (i < text.length && text[i] in map) out.append(map[text[i++]])
                out.append('}')
            }
            return out.toString()
        }

        /** The same line as words on one row, for the clipboard, the search and TalkBack. */
        fun plain(raw: String): String = if (raw.none { it in "\\^_{}$" }) raw else flat(parse(raw)).replace(Regex(" +"), " ").trim()

        private fun flat(f: Formula?): String =
            when (f) {
                null -> ""
                is Text -> f.text
                Space -> " "
                is Row -> f.parts.joinToString("") { flat(it) }
                is Fraction -> group(f.top) + "/" + group(f.bottom)
                is Root -> (if (f.index != null) raise(flat(f.index), ups) else "") + "√" + group(f.body)
                is Script -> flat(f.base) + (f.down?.let { raise(flat(it), downs) } ?: "") + (f.up?.let { raise(flat(it), ups) } ?: "")
                is Matrix -> f.left + f.rows.joinToString("; ") { r -> r.joinToString(" ") { flat(it) } } + f.right
                is Accent -> flat(f.body) + if (f.kind == Kind.ARROW) "\u20D7" else ""
            }

        private fun group(f: Formula) = flat(f).trim().let { if (it.any { c -> c in " +−-=·×/" } && !(it.startsWith("(") && it.endsWith(")"))) "($it)" else it }

        private fun raise(text: String, map: Map<Char, Char>): String {
            val back = map.entries.associate { it.value to it.key } + ('-' to if (map === ups) '⁻' else '₋')
            return if (text.isNotEmpty() && text.all { it in back }) text.map { back.getValue(it) }.joinToString("")
            else (if (map === ups) "^" else "_") + if (text.length > 1) "($text)" else text
        }
    }

    private class Reader(val s: String) {
        var i = 0

        fun all(): Formula = row { false }

        private fun row(stop: () -> Boolean): Formula {
            val parts = mutableListOf<Formula>()
            while (i < s.length && !stop()) {
                when (val c = s[i]) {
                    ' ', '~', '\t' -> { i++; if (parts.lastOrNull() != Space) parts += Space }
                    '^', '_' -> {
                        val (up, down) = scripts()
                        val base = if (parts.isEmpty() || parts.last() == Space) Text("") else parts.removeAt(parts.lastIndex)
                        parts += Script(base, up, down)
                    }
                    '{' -> { i++; parts += row { s[i] == '}' }; i++ }
                    '}' -> i++
                    '\\' -> command()?.let { parts += it }
                    else -> { i++; parts += Text(c.toString() + marks()) }
                }
            }
            return parts.singleOrNull() ?: Row(parts)
        }

        /** Accents that belong to the letter before them. */
        private fun marks(): String {
            val from = i
            while (i < s.length && Character.getType(s[i]).let { it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt() }) i++
            return s.substring(from, i)
        }

        private fun scripts(): Pair<Formula?, Formula?> {
            var up: Formula? = null
            var down: Formula? = null
            while (i < s.length && (s[i] == '^' || s[i] == '_')) {
                val high = s[i++] == '^'
                val part = argument()
                if (high) up = part else down = part
            }
            return up to down
        }

        private fun argument(): Formula {
            while (i < s.length && s[i] == ' ') i++
            if (i >= s.length) return Text("")
            return when (s[i]) {
                '{' -> { i++; row { s[i] == '}' }.also { i++ } }
                '\\' -> command() ?: Text("")
                else -> Text(s[i++].toString())
            }
        }

        /** Words inside \text{…}, with their spaces. */
        private fun words(): Formula {
            while (i < s.length && s[i] == ' ') i++
            return argument()
        }

        private fun command(): Formula? {
            i++
            if (i >= s.length) return null
            if (!s[i].isLetter()) return when (val c = s[i++]) {
                ',', ';', ':', ' ' -> Space
                '!', '\\' -> null
                '|' -> Text("‖")
                else -> Text(c.toString())
            }
            val from = i
            while (i < s.length && s[i].isLetter() && s[i].code < 128) i++
            val name = s.substring(from, i)
            // The space that ends a command is not part of the maths: “\pi r” is πr.
            if (i + 1 < s.length && s[i] == ' ' && (name in names && s[i + 1] != '\\' || symbols[name]?.singleOrNull()?.isLetter() == true && s[i + 1].isLetterOrDigit())) i++
            if (name in names) {
                val word = Row(name.map { Text(it.toString()) })
                if (name in wide && i < s.length && s[i] in "_^") return limits(word)
                // “sin x” keeps a little air, “sin(x)” and “sin²” don’t.
                return if (i < s.length && s[i] in "(^_[") word else Row(listOf(word, Space))
            }
            return when (name) {
                "frac", "dfrac", "tfrac", "cfrac" -> Fraction(argument(), argument())
                "binom" -> argument().let { top -> Matrix(listOf(listOf(top), listOf(argument())), "(", ")") }
                "sqrt" -> {
                    var index: Formula? = null
                    if (i < s.length && s[i] == '[') { i++; index = row { s[i] == ']' }; i++ }
                    Root(argument(), index)
                }
                "text", "mathrm", "mathbf", "textbf", "mathit", "textit", "operatorname", "mathcal", "mathbb", "boldsymbol", "bm", "ce", "rm" -> words()
                "vec", "overrightarrow" -> Accent(argument(), Kind.ARROW)
                "bar", "overline" -> Accent(argument(), Kind.BAR)
                "hat", "widehat" -> Accent(argument(), Kind.HAT)
                "dot", "ddot" -> Accent(argument(), Kind.DOT)
                "cancel", "bcancel", "xcancel" -> Accent(argument(), Kind.CANCEL)
                "boxed", "fbox" -> Accent(argument(), Kind.BOX)
                "xrightarrow", "xlongrightarrow" -> argument().let { over -> Script(Text("→"), over, null, true) }
                "left", "right", "big", "Big", "bigg", "Bigg", "bigl", "bigr", "Bigl", "Bigr" -> fence(name)
                "begin" -> table()
                "end" -> { argument(); null }
                "quad", "qquad", "thinspace" -> Space
                "sum", "prod" -> limits(Text(symbols.getValue(name)))
                else -> symbols[name]?.let { sign -> if (sign in "→⇒⇌⇔↔") Row(listOf(Space, Text(sign), Space)) else Text(sign) } ?: Text(name)
            }
        }

        private fun limits(base: Formula): Formula {
            val (up, down) = scripts()
            return Row(listOf(if (up == null && down == null) base else Script(base, up, down, true), Space))
        }

        private fun fence(name: String): Formula? {
            while (i < s.length && s[i] == ' ') i++
            if (i >= s.length) return null
            val c = s[i]
            if (c == '.') { i++; return null }
            if (c == '\\') return command()
            i++
            return Text(c.toString()).takeIf { name.isNotEmpty() }
        }

        private fun table(): Formula {
            val kind = s.substring(s.indexOf('{', i) + 1, s.indexOf('}', i))
            i = s.indexOf('}', i) + 1
            if (kind.startsWith("array") && i < s.length && s[i] == '{') i = s.indexOf('}', i) + 1
            val rows = mutableListOf(mutableListOf<Formula>())
            fun ends() = s.startsWith("\\end", i)
            while (i < s.length && !ends()) {
                rows.last() += row { s[i] == '&' || s.startsWith("\\\\", i) || ends() }
                if (i < s.length && s[i] == '&') i++
                else if (s.startsWith("\\\\", i)) { i += 2; rows += mutableListOf<Formula>() }
            }
            if (i < s.length) i = s.indexOf('}', i) + 1
            val (l, r) = when (kind) {
                "pmatrix" -> "(" to ")"
                "vmatrix" -> "|" to "|"
                "cases" -> "{" to ""
                "bmatrix" -> "[" to "]"
                else -> "" to ""
            }
            return Matrix(rows.filter { row -> row.any { it != Row(emptyList()) } }, l, r)
        }
    }

    /** Places every letter and stroke, in the order a hand would write them. */
    class Setter(private val ruler: Ruler, private val shaky: () -> Float = { 0f }) {
        private fun shift(p: Pen, x: Float, y: Float): Pen =
            when (p) {
                is Glyph -> p.copy(x = p.x + x, y = p.y + y)
                is Stroke -> Stroke(FloatArray(p.points.size) { p.points[it] + if (it % 2 == 0) x else y }, p.tinted)
            }

        private fun Box.at(x: Float, y: Float) = pens.map { shift(it, x, y) }

        /** The pieces of a line between which it may be broken. */
        fun words(f: Formula, size: Float): List<Box> {
            val parts = if (f is Row) f.parts else listOf(f)
            val out = mutableListOf<Box>()
            var word = mutableListOf<Formula>()
            fun flush() { if (word.isNotEmpty()) out += set(Row(word), size); word = mutableListOf() }
            fun walk(all: List<Formula>) { for (p in all) if (p == Space) flush() else if (p is Row && p.parts.any { it == Space }) walk(p.parts) else word += p }
            walk(parts)
            flush()
            return out
        }

        fun set(f: Formula, size: Float): Box =
            when (f) {
                is Text -> text(f.text, size)
                Space -> Box(emptyList(), size * .27f, 0f, 0f)
                is Row -> row(f.parts.map { it to set(it, size) }, size)
                is Fraction -> fraction(f, size)
                is Root -> root(f, size)
                is Script -> if (f.over) limits(f, size) else script(f, size)
                is Matrix -> matrix(f, size)
                is Accent -> accent(f, size)
            }

        private fun text(t: String, size: Float): Box {
            if (t.isEmpty()) return Box(emptyList(), 0f, size * .7f, size * .1f)
            val big = if (t in "∑∏∫∮∬∭") 1.5f else 1f
            val s = size * big
            val w = ruler.width(t, s)
            val air = if (t in "=≈≤≥≠<>→⇒⇌⇔+−±×÷∝≡") size * .14f else 0f
            return Box(listOf(Glyph(t, air, if (big > 1) size * .22f else 0f, s, w)), w + air * 2, size * if (big > 1) 1.05f else .74f, size * if (big > 1) .42f else .22f)
        }

        private fun row(parts: List<Pair<Formula, Box>>, size: Float): Box {
            var x = 0f
            var up = size * .5f
            var down = 0f
            val high = parts.maxOfOrNull { it.second.up } ?: 0f
            val low = parts.maxOfOrNull { it.second.down } ?: 0f
            val pens = mutableListOf<Pen>()
            for ((f, box) in parts) {
                val sign = (f as? Text)?.text
                // Brackets grow around a fraction.
                if (sign != null && sign.length == 1 && sign[0] in "()[]{}|" && high + low > size * 1.35f) {
                    val fence = fence(sign[0], high + size * .05f, low + size * .05f, size)
                    pens += fence.at(x, 0f)
                    x += fence.width
                } else {
                    pens += box.at(x, 0f)
                    x += box.width
                }
                up = max(up, box.up)
                down = max(down, box.down)
            }
            return Box(pens, x, up, down)
        }

        /** A bracket as tall as what it holds. */
        private fun fence(c: Char, up: Float, down: Float, size: Float): Box {
            val w = size * .26f
            val a = -up
            val b = down
            val m = (a + b) / 2
            fun curve(open: Boolean): FloatArray = FloatArray(26) { k ->
                val t = k / 2 / 12f
                val bow = 1 - (2 * t - 1) * (2 * t - 1)
                if (k % 2 == 0) (if (open) w * (.85f - .6f * bow) else w * (.15f + .6f * bow)) else a + (b - a) * t
            }
            val line = when (c) {
                '(' -> curve(true)
                ')' -> curve(false)
                '[' -> floatArrayOf(w * .85f, a, w * .3f, a, w * .3f, b, w * .85f, b)
                ']' -> floatArrayOf(w * .15f, a, w * .7f, a, w * .7f, b, w * .15f, b)
                '{' -> floatArrayOf(w * .95f, a, w * .55f, a + w * .5f, w * .55f, m - w * .4f, w * .15f, m, w * .55f, m + w * .4f, w * .55f, b - w * .5f, w * .95f, b)
                '}' -> floatArrayOf(w * .05f, a, w * .45f, a + w * .5f, w * .45f, m - w * .4f, w * .85f, m, w * .45f, m + w * .4f, w * .45f, b - w * .5f, w * .05f, b)
                else -> floatArrayOf(w * .5f, a, w * .5f + shaky() * .5f, b)
            }
            return Box(listOf(Stroke(line)), w * 1.1f, up, down)
        }

        private fun fraction(f: Fraction, size: Float): Box {
            val s = max(size * .84f, 11f)
            val a = set(f.top, s)
            val b = set(f.bottom, s)
            val w = max(a.width, b.width) + size * .34f
            val bar = -size * .27f
            val gap = size * .15f
            val top = bar - gap - a.down
            val bottom = bar + gap + b.up
            val line = Stroke(floatArrayOf(size * .06f, bar + shaky() * .7f, w * .5f, bar - .5f, w - size * .04f, bar + shaky() * .7f))
            return Box(a.at((w - a.width) / 2, top) + line + b.at((w - b.width) / 2, bottom), w + size * .1f, -(top - a.up), bottom + b.down)
        }

        private fun root(f: Root, size: Float): Box {
            val b = set(f.body, size)
            val high = b.up + size * .16f
            val hook = size * .5f
            val end = hook + b.width + size * .1f
            val sign = Stroke(floatArrayOf(0f, -size * .22f, size * .1f, -size * .3f, size * .24f, b.down * .8f + size * .02f, hook - size * .04f, -high, end * .6f, -high - .6f, end, -high + shaky() * .6f))
            val index = f.index?.let { set(it, size * .5f) }
            return Box((index?.at(-size * .02f, -size * .42f).orEmpty()) + sign + b.at(hook, 0f), end + size * .1f, high + size * .08f, b.down)
        }

        private fun script(f: Script, size: Float): Box {
            val base = set(f.base, size)
            val s = max(size * .62f, 9f)
            val up = f.up?.let { set(it, s) }
            val down = f.down?.let { set(it, s) }
            val tall = (f.base as? Text)?.text?.let { it in "∫∮∬∭" } == true
            val raise = if (tall) -base.up + s * .5f else -max(size * .4f, base.up - s * .42f)
            val lower = if (tall) base.down + s * .1f else max(size * .2f, base.down - s * .1f)
            val x = base.width - (if (tall) size * .06f else 0f) + size * .02f
            val pens = base.pens + down?.at(x - (if (tall) size * .14f else 0f), lower).orEmpty() + up?.at(x, raise).orEmpty()
            return Box(pens, x + max(up?.width ?: 0f, down?.width ?: 0f) + size * .05f, max(base.up, (up?.up ?: 0f) - raise), max(base.down, (down?.down ?: 0f) + lower))
        }

        private fun limits(f: Script, size: Float): Box {
            val base = set(f.base, size)
            val s = max(size * .55f, 9f)
            val up = f.up?.let { set(it, s) }
            val down = f.down?.let { set(it, s) }
            val w = maxOf(base.width, up?.width ?: 0f, down?.width ?: 0f)
            val raise = up?.let { -(base.up + it.down + size * .04f) } ?: 0f
            val lower = down?.let { base.down + it.up + size * .02f } ?: 0f
            val pens = base.at((w - base.width) / 2, 0f) + down?.at((w - down.width) / 2, lower).orEmpty() + up?.at((w - up.width) / 2, raise).orEmpty()
            return Box(pens, w + size * .06f, max(base.up, (up?.up ?: 0f) - raise), max(base.down, (down?.down ?: 0f) + lower))
        }

        private fun matrix(f: Matrix, size: Float): Box {
            val s = size * .9f
            val cells = f.rows.map { row -> row.map { set(it, s) } }
            val cols = cells.maxOfOrNull { it.size } ?: 0
            val wide = List(cols) { c -> cells.maxOf { it.getOrNull(c)?.width ?: 0f } }
            val gap = size * .55f
            val lead = size * .16f
            val total = cells.sumOf { row -> ((row.maxOfOrNull { it.up } ?: 0f) + (row.maxOfOrNull { it.down } ?: 0f) + lead).toDouble() }.toFloat() - lead
            val left = if (f.left.isEmpty()) null else fence(f.left[0], total / 2 + size * .3f, total / 2 - size * .2f, size)
            val pens = mutableListOf<Pen>()
            left?.let { pens += it.pens }
            var y = -total / 2 - size * .27f
            val from = (left?.width ?: 0f) + size * .1f
            for (row in cells) {
                y += row.maxOfOrNull { it.up } ?: 0f
                var x = from
                for ((c, cell) in row.withIndex()) {
                    pens += cell.at(x + if (f.left == "{") 0f else (wide[c] - cell.width) / 2, y)
                    x += wide[c] + gap
                }
                y += (row.maxOfOrNull { it.down } ?: 0f) + lead
            }
            var w = from + wide.sum() + gap * (cols - 1).coerceAtLeast(0) + size * .1f
            if (f.right.isNotEmpty()) fence(f.right[0], total / 2 + size * .3f, total / 2 - size * .2f, size).let { pens += it.at(w, 0f); w += it.width }
            return Box(pens, w + size * .05f, total / 2 + size * .32f, total / 2 - size * .1f)
        }

        private fun accent(f: Accent, size: Float): Box {
            val b = set(f.body, size)
            val y = -b.up - size * .04f
            val w = b.width
            val extra: FloatArray = when (f.kind) {
                Kind.BAR -> floatArrayOf(w * .04f, y, w * .96f, y - .4f)
                Kind.ARROW -> floatArrayOf(0f, y, w, y, w - size * .13f, y - size * .09f, w, y, w - size * .13f, y + size * .09f)
                Kind.HAT -> floatArrayOf(w * .18f, y + size * .03f, w * .5f, y - size * .1f, w * .82f, y + size * .03f)
                Kind.DOT -> floatArrayOf(w * .5f, y, w * .5f + .6f, y + .6f)
                Kind.CANCEL -> floatArrayOf(-size * .04f, b.down * .7f, w + size * .04f, -b.up * .95f)
                Kind.BOX -> floatArrayOf(-size * .1f, y, w + size * .12f, y, w + size * .12f, b.down + size * .08f, -size * .1f, b.down + size * .08f, -size * .1f, y)
            }
            return Box(b.pens + Stroke(extra, f.kind == Kind.CANCEL), w + if (f.kind == Kind.BOX) size * .2f else 0f, b.up + size * .16f, b.down + if (f.kind == Kind.BOX) size * .1f else 0f)
        }
    }
}
