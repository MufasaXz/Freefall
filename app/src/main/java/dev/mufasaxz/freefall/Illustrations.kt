package dev.mufasaxz.freefall

import android.graphics.Matrix
import android.graphics.Path
import androidx.core.graphics.PathParser
import dev.mufasaxz.freefall.control.BluInk.Stroke
import kotlin.math.*

/** Small original drawings for when a connected model can't return a complete sketch. */
internal object Illustrations {
    private const val DEEP = 0xff152145
    private const val SEA = 0xff3677d6
    private const val BLUE = 0xff36b6df
    private const val MINT = 0xff72e4d3
    private const val LIGHT = 0xffd8f9f6
    private const val TEAL = 0xff177c91
    private const val GOLD = 0xffffcf7e
    private const val VIOLET = 0xff9470e8
    private const val PINK = 0xfff597b8

    private class Page {
        val art = mutableListOf<Stroke>()
        private val mirror = Matrix().apply { setScale(-1f, 1f, 50f, 50f) }
        var symmetric = false

        fun path(color: Long, width: Float, line: String) =
            mark(PathParser.createPathFromPathData(line), color, width)

        fun dot(x: Float, y: Float, r: Float, color: Long) =
            mark(Path().apply { addCircle(x, y, r, Path.Direction.CW) }, color, .42f)

        private fun mark(path: Path, color: Long, width: Float) {
            art += Stroke(path, color.toInt(), width)
            if (symmetric)
                art += Stroke(Path(path).apply { transform(mirror) }, color.toInt(), width)
        }
    }

    fun detailed(idea: String): List<Stroke>? {
        val subject = idea.removePrefix("very ").removePrefix("detailed ").removePrefix("colorful ")
        return when {
            subject == "cat" || DrawingRequest.kitten(subject) -> SketchExamples.kitten()
            subject in setOf("butterfly", "blue butterfly", "morpho butterfly", "blue morpho") ->
                butterfly()
            subject in setOf("whale", "blue whale", "whail", "wale") -> whale()
            else -> null
        }
    }

    /** The veins form separate closed cells. Their reflected copies meet at the thorax. */
    fun butterfly() =
        Page().run {
            symmetric = true
            path(
                DEEP,
                1.1f,
                "M48 48 C38 40 15 38 14 55 Q12 60 15 64 Q14 69 19 70 Q17 76 24 77 Q24 83 32 81 Q37 87 41 80 C47 78 51 60 48 48Z",
            )
            path(SEA, .55f, "M47 51 C36 45 17 42 17 56 Q25 45 47 54 Z")
            path(BLUE, .56f, "M46 55 Q20 45 18 61 Q21 67 28 62 Q36 57 46 55Z")
            path(TEAL, .6f, "M46 56 C33 58 18 69 23 72 C28 75 32 64 46 56Z")
            path(MINT, .55f, "M46 58 C41 62 28 70 29 76 C36 80 39 66 46 58Z")
            path(VIOLET, .7f, "M47 58 Q33 77 39 77 Q46 74 47 58Z")
            path(
                DEEP,
                .94f,
                "M49 51 Q44 28 28 17 C21 12 6 5 3 11 Q3 16 6 19 Q4 23 8 28 Q6 31 10 35 Q10 41 15 43 Q16 47 24 50 C31 53 37 48 49 51Z",
            )
            path(BLUE, .7f, "M46 43 C40 29 22 14 12 14 Q19 21 29 30 Q40 44 46 43Z")
            path(MINT, .6f, "M38 38 Q22 19 12 20 Q13 27 24 32Z")
            path(SEA, .58f, "M32 37 L15 28 Q11 30 16 35 Q23 39 32 37Z")
            path(TEAL, .63f, "M45 46 C38 39 16 36 16 40 C21 49 34 42 45 46Z")
            path(BLUE, .55f, "M45 48 Q34 44 23 46 C25 49 27 50 33 49Z")
            path(LIGHT, .5f, "M17 16 Q34 24 42 37")
            path(LIGHT, .45f, "M22 58 Q27 54 36 55")
            path(GOLD, .42f, "M39 45 Q33 43 26 44")
            for (i in 0..7) {
                val f = i / 7f
                dot(
                    6 + 10 * f * f,
                    12 + 29 * f,
                    if (i % 3 == 0) 1.08f else .67f,
                    if (i < 4) GOLD else LIGHT,
                )
            }
            for (i in 0..6) {
                val angle = 3.15f - i * .302f
                dot(
                    32 + 16 * cos(angle),
                    58 + 21 * sin(angle),
                    .82f,
                    if (i % 2 == 0) LIGHT else PINK,
                )
            }
            for ((x, y) in listOf(22f to 59f, 32f to 74f, 18f to 24f)) {
                dot(x, y, 2.15f, DEEP)
                dot(x, y, 1.35f, GOLD)
                dot(x + .2f, y - .2f, .67f, DEEP)
                dot(x + .3f, y - .6f, .27f, LIGHT)
            }
            path(LIGHT, .43f, "M49 39 Q46 24 38 21")
            dot(38f, 21f, .83f, GOLD)
            path(MINT, .42f, "M49 52 Q42 53 41 59")
            path(MINT, .4f, "M48 43 Q42 40 40 36")
            symmetric = false
            path(DEEP, .8f, "M50 40 C45 40 47 65 50 71 C53 65 55 40 50 40Z")
            path(MINT, .53f, "M50 40 Q47 48 50 56 Q53 48 50 40Z")
            for (i in 0..4) path(GOLD, .48f, "M48.9 ${56 + 2*i} q1.1 1 2.2 0")
            dot(50f, 39f, 2.3f, TEAL)
            dot(49.2f, 38.2f, .55f, LIGHT)
            art
        }

    fun whale() =
        Page().run {
            path(
                SEA,
                .86f,
                "M7 57 C2 37 24 25 44 37 C62 47 68 66 83 48 C76 44 72 34 74 27 Q85 27 87 38 Q92 29 98 31 Q98 44 89 50 C84 65 66 80 38 78 Q11 77 7 57Z",
            )
            path(BLUE, .6f, "M8 52 C9 31 40 24 56 49 Q72 67 85 48 C78 65 53 57 38 52 Q21 46 8 52Z")
            path(MINT, .52f, "M76 29 Q84 32 85 44 Q79 41 76 29Z")
            path(MINT, .5f, "M89 44 Q91 35 96 33 Q95 41 89 44Z")
            path(LIGHT, .76f, "M8 59 C19 64 28 55 43 61 Q63 71 80 60 C59 84 17 81 8 59Z")
            for (i in 0..4) path(
                TEAL,
                .42f,
                "M${13+i*5} ${62-i/2} Q${18+i*5} ${70+i} ${28+i*6} ${74+i/2}",
            )
            path(SEA, .76f, "M38 58 C46 59 56 66 59 75 Q45 75 38 58Z")
            path(BLUE, .52f, "M43 62 Q53 66 56 73 Q48 69 43 62Z")
            path(LIGHT, .6f, "M15 40 Q25 33 38 37")
            path(DEEP, .78f, "M8 57 Q16 62 24 57")
            dot(27f, 51.4f, 2.65f, DEEP)
            dot(26.3f, 50.3f, .85f, LIGHT)
            dot(28f, 52.3f, .45f, BLUE)
            path(PINK, 1.6f, "M31 54 Q32 55 34 54")
            for (i in 0..10) dot(
                36 + i * 2.35f,
                43 + sin(i * .4f) * 2f + i * .79f,
                .38f + i % 3 * .16f,
                LIGHT,
            )
            path(MINT, .56f, "M31 30 C28 8 14 13 13 21 C14 24 16 23 18 20 Q24 15 31 30Z")
            path(BLUE, .55f, "M32 30 C34 5 53 10 49 20 C46 23 44 20 43 17 Q39 14 32 30Z")
            path(LIGHT, .42f, "M32 23 Q32 14 29 12")
            for ((x, y) in
                listOf(11f to 26f, 33f to 10f, 52f to 22f, 57f to 31f, 21f to 25f, 42f to 24f)) {
                dot(x, y, 1.45f, BLUE)
                dot(x - .3f, y - .45f, .46f, LIGHT)
            }
            for (i in 0..2) {
                path(
                    if (i == 0) MINT else SEA,
                    .52f,
                    "M${10+i*9} ${81+i*4} q7 -2 14 0 t14 0 t14 0 t14 0",
                )
            }
            path(GOLD, .5f, "M66 18 Q67 24 71 24 Q67 25 66 30 Q65 25 61 24 Q65 24 66 18Z")
            art
        }
}
