package dev.mufasaxz.skydive

import android.graphics.Path
import androidx.core.graphics.PathParser

enum class Tool {
    ARROW,
    OVAL,
    RECT,
    LIGHT,
}

fun shapeCommand(text: String): Pair<Tool, String>? {
    val value =
        text
            .trim()
            .lowercase()
            .removeSuffix(" on the screen")
            .removeSuffix(" on screen")
            .removePrefix("draw ")
            .removePrefix("an ")
            .removePrefix("a ")
    for ((prefix, tool) in
        listOf(
            "circle around" to Tool.OVAL,
            "circle" to Tool.OVAL,
            "ring" to Tool.OVAL,
            "box around" to Tool.RECT,
            "box" to Tool.RECT,
            "rectangle around" to Tool.RECT,
            "arrow pointing to" to Tool.ARROW,
            "arrow to" to Tool.ARROW,
            "point to" to Tool.ARROW,
            "spotlight" to Tool.LIGHT,
            "focus on" to Tool.LIGHT,
        )) {
        if (value.startsWith("$prefix ")) {
            val target = value.drop(prefix.length).trim().removePrefix("the ")
            if (target.isNotEmpty()) return tool to target
        }
    }
    return null
}

object Markings {
    private const val round = "M50,5 A45,45 0,1 1,49.99,5 Z"
    private const val eyes = " M34,35 v6 M66,35 v6 "
    private const val smile = "M29,58 Q50,86 71,58"
    private val drawings =
        mapOf(
            "face" to round + eyes + smile,
            "sad face" to round + eyes + "M29,72 Q50,45 71,72",
            "wink" to round + " M27,40 Q34,32 41,40 M66,35 v6 " + smile,
            "cat" to
                "M12,52 L12,11 L34,28 Q50,23 66,28 L88,11 L88,52 C99,101 1,101 12,52 M34,49 v3 M66,49 v3 M45,60 L50,64 L55,60 Z M50,64 Q42,74 36,67 M50,64 Q58,74 64,67 M28,62 L4,58 M28,67 L4,71 M72,62 L96,58 M72,67 L96,71",
            "circle" to round,
            "heart" to "M50,90 C-38,26 29,-9 50,28 C71,-9 138,26 50,90 Z",
            "star" to "M50,4 L62,36 L97,36 L69,57 L80,92 L50,72 L20,92 L31,57 L3,36 L38,36 Z",
            "square" to "M8,8 H92 V92 H8 Z",
            "rectangle" to "M4,18 H96 V82 H4 Z",
            "triangle" to "M50,6 L96,88 H4 Z",
            "arrow" to "M9,91 L90,10 H49 M90,10 V51",
            "house" to "M4,48 L50,6 L96,48 M15,39 V93 H85 V39 M39,93 V61 H61 V93",
            "mountains" to "M3,84 L37,13 L61,64 L75,35 L97,84 Z M23,42 L30,46 L37,40 L44,46 L51,42",
            "check mark" to "M8,48 L39,79 L92,17",
            "flower" to
                "M50,55 C-10,83 -10,23 36,35 C7,-6 93,-6 64,35 C110,23 110,83 50,55 V98 M50,90 Q78,90 78,70 Q52,70 50,90 M50,30 A10,10 0,1 1,49.99,30 Z",
        )

    fun illustration(raw: String): Path? {
        val value =
            Commands.clean(raw)
                .removePrefix("me ")
                .removePrefix("an ")
                .removePrefix("a ")
                .removeSuffix(" on the screen")
                .removeSuffix(" on screen")
        val key =
            when (value) {
                "smiley",
                "smiley face",
                "smiling face",
                "happy face",
                "smile" -> "face"
                "check",
                "tick" -> "check mark"
                "mountain" -> "mountains"
                else -> value
            }
        return drawings[key]?.let { PathParser.createPathFromPathData(it) }
    }

    // Model output can only describe bounded strokes, never commands or markup.
    fun strokes(raw: String): Path? {
        if (raw.length !in 7..4000) return null
        val lines = raw.trim().lines()
        if (lines.size > 24) return null
        val path = Path()
        for (line in lines) {
            val pts =
                line.trim().split(Regex("[ ,]+")).map {
                    it.toIntOrNull()?.takeIf { n -> n in 0..100 }?.toFloat() ?: return null
                }
            if (pts.size !in 4..160 || pts.size % 2 != 0) return null
            path.moveTo(pts[0], pts[1])
            for (i in 2 until pts.size step 2) path.lineTo(pts[i], pts[i + 1])
        }
        return path
    }
}
