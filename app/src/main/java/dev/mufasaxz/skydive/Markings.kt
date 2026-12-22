package dev.mufasaxz.skydive

import android.graphics.Matrix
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
            .removeSuffix(" on my screen")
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
            "blu" to
                "M24,29C7,12 -2,26 15,43 M76,29C93,12 102,26 85,43 M45,20Q37,9 45,9Q50,9 50,16Q53,6 59,10Q64,13 55,20C95,21 102,75 50,72C-2,75 5,21 45,20ZM50,41C8,25 14,71 50,66C86,71 92,25 50,41ZM36,48v4 M64,48v4 M46,56Q48,60 50,56Q52,60 54,56 M25,66Q47,87 77,66 M27,69L11,68L13,74L7,78L30,76 M29,73Q11,72 26,82Q31,86 36,78 M71,73Q89,72 74,82Q69,86 64,78 M30,83 Q50,97 70,83 M50,73l3,5 6,1 -5,4 1,5 -5,-3 -5,3 1,-5 -5,-4 6,-1Z",
            "landscape" to
                "M2,67L28,21 53,57 70,32 98,68 M19,37L25,39 29,34 34,39 39,37 M45,33 A12,12 0,1 1,65,27 M3,70Q37,57 96,75 M2,82Q51,66 98,84 M29,76Q87,82 40,86Q12,90 76,96 M12,10q5,-4 10,2q5,-5 10,-3 M82,17q4,-2 6,2q3,-3 6,-2",
            "dog" to
                "M24,30Q50,8 76,30L84,64C84,102 16,102 16,64Z M24,30Q5,23 4,60Q11,72 18,57 M76,30Q95,23 96,60Q89,72 82,57 M33,44v4 M67,44v4 M40,59Q50,56 60,59L50,67Z M50,67Q41,78 33,68 M50,67Q59,78 67,68 M44,73Q50,93 56,73",
            "tree" to
                "M44,66Q30,83 14,69Q1,55 16,42Q8,21 34,22Q51,-7 68,23Q90,22 85,44Q101,65 79,71Q63,75 56,66 M34,95Q56,79 46,43 M64,95Q51,84 55,50 M44,59L30,47 M56,64L68,49 M13,95H87",
            "sun" to
                "M50,24A26,26 0,1 1,49.99,24Z M50,4V15 M50,85V96 M4,50H15 M85,50H96 M18,18L26,26 M74,74L82,82 M18,82L26,74 M74,26L82,18 M40,43v3 M60,43v3 M43,56Q50,66 57,56",
            "moon" to
                "M60,6A44,44 0,1 0,94,67A40,40 0,0 1,60,6Z M76,12L81,27 96,32 81,37 76,52 71,37 56,32 71,27Z",
            "cloud" to
                "M22,77C-3,77 0,43 19,43C15,13 62,6 67,36C90,25 99,47 89,56C102,70 85,78 76,77Z",
            "rainbow" to
                "M4,76 A46,53 0,0 1,96,76H72A22,28 0,0 0,28,76Z M12,76A38,45 0,0 1,88,76 M20,76A30,37 0,0 1,80,76",
            "fish" to
                "M6,50Q35,4 74,43L95,25Q85,50 95,75L74,57Q35,96 6,50ZM26,43v3 M34,30Q52,50 34,70 M6,50l12,4 M13,26a6,6 0,1 1,.01,0 M25,12a4,4 0,1 1,.01,0",
            "bird" to
                "M18,34C18,9 57,10 59,34Q64,59 94,52Q80,91 42,79Q18,72 18,44L3,40ZM31,30v3 M39,47Q63,48 71,62Q39,73 39,47 M47,81l-7,11 M57,81l-6,11",
            "butterfly" to
                "M47,39C-9,-24 -1,61 27,54C-12,96 45,101 47,62 M53,39C109,-24 101,61 73,54C112,96 55,101 53,62 M50,34C60,34 54,75 50,75C46,75 40,34 50,34 M50,34Q48,15 39,14 M50,34Q52,15 61,14 M25,37L39,49 M75,37L61,49",
            "car" to
                "M14,68H5V49L20,44L34,25H65L82,45L95,50V68H85 M66,68H34 M26,44H75L63,30H36Z M51,30V44 M24,58A10,10 0,1 1,23.99,58Z M76,58A10,10 0,1 1,75.99,58Z",
            "diamond" to "M6,31L24,12H76L94,31L50,90Z M6,31H94 M50,90L30,31L50,12L70,31Z",
            "infinity" to "M50,50C-12,-31 -12,131 50,50C112,-31 112,131 50,50Z",
            "india flag" to
                "M10,96V8H93V63H10 M10,26H93 M10,45H93 M51,26A9,9 0,1 1,50.99,26 M51,26V45 M42,35H60 M45,29L57,41 M45,41L57,29",
            "whale" to
                "M7,60Q1,28 32,28C62,28 52,67 81,57Q69,46 73,34Q88,38 88,46Q92,36 99,38Q99,53 88,59Q74,91 28,81Q10,79 7,60Z M8,63Q22,67 29,61 M24,50v2 M39,67Q57,90 57,64 M35,23Q37,7 49,15 M32,22Q25,10 21,18",
            "dart" to "M4,37 L96,9 L67,93 L44,62 L26,80 L28,55 Z M28,55L96,9L44,62 M26,80L36,57",
            "rocket" to
                "M25,57 Q47,8 91,9 Q92,54 43,75 Z M27,52Q10,50 6,70L25,64 M47,74Q52,91 29,95L36,72 M23,72L8,88 M30,79L20,92 M55,30A10,10 0,1 1,54.99,30Z",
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

    val gallery
        get() = drawings.keys.toList()

    fun illustration(raw: String): Path? {
        val value =
            Commands.clean(raw)
                .removePrefix("me ")
                .removePrefix("the ")
                .removePrefix("an ")
                .removePrefix("a ")
                .removeSuffix(" on my screen")
                .removeSuffix(" on the screen")
                .removeSuffix(" on screen")
        val parts = value.split(Regex(""",? and |, | beside | next to | with """))
        if (parts.size > 1) {
            if (parts.size > 4) return null
            val combined = Path()
            val width = 100f / parts.size
            for ((i, part) in parts.withIndex()) {
                val shape = illustration(part) ?: return null
                combined.addPath(
                    shape,
                    Matrix().apply {
                        setScale(width / 100, width / 100)
                        postTranslate(i * width, (100 - width) / 2)
                    },
                )
            }
            return combined
        }
        val key =
            when (value) {
                "smiley",
                "smiley face",
                "smiling face",
                "happy face",
                "smile" -> "face"
                "check",
                "tick" -> "check mark"
                "kitten",
                "kitty",
                "cat face" -> "cat"
                "puppy",
                "dog face" -> "dog"
                "bunny",
                "rabbit",
                "sky bunny",
                "yourself" -> "blu"
                "whail",
                "wail",
                "wale" -> "whale"
                "indian flag",
                "flag of india",
                "tiranga" -> "india flag"
                "love",
                "love heart" -> "heart"
                "scenery",
                "nature",
                "sunrise",
                "sunset" -> "landscape"
                "ball",
                "round" -> "circle"
                "box" -> "square"
                "bot",
                "robot",
                "blue" -> "blu"
                "paper plane",
                "paper dart",
                "paper airplane" -> "dart"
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
