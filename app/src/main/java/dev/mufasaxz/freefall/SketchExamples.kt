package dev.mufasaxz.freefall

import androidx.core.graphics.PathParser
import dev.mufasaxz.freefall.control.BluInk.Stroke

/** Hand-drawn offline example. One contour per pen lift, in playback order. */
object SketchExamples {
    private const val INDIGO = 0xff6345ad
    private const val GOLD = 0xffed9b37
    private const val CORAL = 0xffeb5282
    private const val LILAC = 0xffa78aed

    fun kitten(): List<Stroke> = buildList {
        fun line(color: Long, width: Float, data: String) {
            add(Stroke(PathParser.createPathFromPathData(data), color.toInt(), width))
        }

        // Broad colour regions behind the small marks and whiskers.
        line(0xffffcf87, 1.8f, "M41 50 C53 30 84 33 88 53 C93 70 74 74 56 73 Q42 73 41 50 Z")
        // Pointed ears, a tuft, and round cheeks.
        line(
            0xffffdc9b,
            2.15f,
            "M19 67 Q7 62 13 48 Q10 37 13 27 Q15 24 27 34 Q30 33 33 33 Q31 30 31 29 Q35 29 38 33 Q41 33 44 34 Q52 26 56 26 Q59 33 57 47 Q65 61 51 67 Q35 75 19 67 Z",
        )
        line(CORAL, 1.85f, "M17 41 L17 33 L23 38 Z")
        line(CORAL, 1.85f, "M48 38 L54 32 L53 41 Z")
        line(GOLD, 2.9f, "M29 38 L30 41")
        line(GOLD, 2.9f, "M35 37 V42")
        line(GOLD, 2.9f, "M41 38 L40 41")

        // The back and striped tail wrap around the paws.
        line(INDIGO, 2.15f, "M58 40 C70 34 83 39 87 50")
        line(GOLD, 3f, "M66 41 Q65 43 65 47")
        line(GOLD, 3f, "M74 42 Q72 44 72 49")
        line(
            0xffffcb7a,
            2.15f,
            "M82 58 C81 46 96 47 95 60 C94 73 81 76 67 75 Q60 75 60 70 Q60 65 68 65 Q84 66 82 58 Z",
        )
        line(GOLD, 2.5f, "M87 54 Q88 53 90 54")
        line(GOLD, 2.5f, "M84 64 Q87 65 88 67")
        line(GOLD, 2.5f, "M77 68 L78 72")
        line(0xffffeed2, 2f, "M17 70 C17 62 32 62 32 70 Q32 75 24 75 Q17 75 17 70 Z")
        line(INDIGO, 1.25f, "M22 71 V74")
        line(INDIGO, 1.25f, "M26 71 V74")
        line(INDIGO, 1.85f, "M32 70 Q35 71 38 70")
        line(0xffffeed2, 2f, "M38 70 C38 62 53 62 53 70 Q53 75 45 75 Q38 75 38 70 Z")
        line(INDIGO, 1.25f, "M43 71 V74")
        line(INDIGO, 1.25f, "M47 71 V74")
        line(INDIGO, 1.85f, "M53 71 Q56 73 60 73")

        // Sleepy expression, sleepy whiskers.
        line(INDIGO, 2.15f, "M20 50 Q24 56 29 50")
        line(INDIGO, 2.15f, "M41 50 Q45 56 50 50")
        line(CORAL, 2.4f, "M20 57 L23 57")
        line(CORAL, 2.4f, "M47 57 L50 57")
        line(INDIGO, 1.45f, "M30 59 Q32 62 35 58 Q38 62 40 59")
        line(CORAL, 2.15f, "M33.5 56 L35 57.5 L36.5 56 Z")
        line(INDIGO, 1.25f, "M15 55 L5 53")
        line(INDIGO, 1.25f, "M15 59 L6 62")
        line(INDIGO, 1.25f, "M55 55 L65 53")
        line(INDIGO, 1.25f, "M55 59 L64 62")
        line(LILAC, 1.7f, "M10 79 Q48 82 86 79")
        line(LILAC, 1.25f, "M30 84 H52")

        // A tiny constellation and a final floating heart.
        line(LILAC, 1.6f, "M32 22 L36 21 L33 26 L37 25")
        line(LILAC, 1.8f, "M41 15 L48 13 L43 21 L50 19")
        line(GOLD, 1.4f, "M87 26 Q87 30 91 31 Q87 32 87 36 Q86 32 82 31 Q86 30 87 26 Z")
        line(
            CORAL,
            2.2f,
            "M71 31 C68 28 58 24 61 17 C63 13 68 14 70 18 C72 12 79 11 80 17 C81 22 74 28 71 31 Z",
        )
        line(CORAL, 1.3f, "M64.5 19 Q65 17 66.5 18")
    }
}
