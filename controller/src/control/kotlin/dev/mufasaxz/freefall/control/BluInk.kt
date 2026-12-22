package dev.mufasaxz.freefall.control

import android.graphics.Path
import androidx.annotation.WorkerThread
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A single paper sketch with the connected Home model. Uses the validated stroke format,
 * spline interpolation and pen palette (Larry Wang, MIT, see controller/LICENSE). The prompt never
 * includes screen contents and the result cannot trigger a device action.
 */
class BluInk {
    /** Centerline and pen diameter on a 100 × 100 page. Treat the shared path as read-only. */
    class Stroke(val path: Path, val color: Int, val width: Float)

    private val session = ModelSession.tasks
    @Volatile private var retry: BluInk? = null
    private val started = AtomicBoolean()
    @Volatile private var request: PlannerClient? = null
    @Volatile private var cancelled = false

    fun cancel() {
        cancelled = true
        request?.cancel()
        retry?.cancel()
    }

    private fun connected() =
        !cancelled &&
            session != null &&
            ModelSession.tasks === session &&
            session.config.isValid &&
            !session.config.isRealtime

    /**
     * Calls [preview] on this worker with cumulative complete rows. The final result reuses those
     * rows. Discard previews if the request fails, is cancelled or returns invalid art.
     */
    @WorkerThread
    fun draw(prompt: String, preview: ((List<Stroke>) -> Unit)? = null): List<Stroke>? {
        val model = session ?: return null
        if (!started.compareAndSet(false, true) || !connected()) return null
        val subject = prompt.trim()
        val goal = "Draw $subject"
        if (subject.isEmpty() || !standaloneMessage(goal)) return null
        val turn =
            AgentTurn(goal, null, emptyList(), emptyList(), standalone = true, artOnly = true)
        val rows = mutableListOf<InkStroke>()
        val strokes = mutableListOf<Stroke>()
        val stream =
            preview?.let { emit ->
                InkStream { chunk ->
                    if (connected()) {
                        rows.addAll(chunk)
                        chunk.mapTo(strokes) { it.vector() }
                        emit(strokes.toList())
                    }
                }
            }
        var next: ModelSession? = null
        val client = model.newRequest { next = it }
        request = client
        return try {
            if (!connected()) return null
            val result = client.next(turn, stream?.let { it::feed })
            // No device action or accepted stream is replayed. Only the rejected paper request
            // can start again on this session's verified standby connection.
            if (next != null && rows.isEmpty() && !cancelled && ModelSession.tasks === next) {
                val alternate = BluInk()
                retry = alternate
                if (cancelled || alternate.session !== next) return null
                return alternate.draw(prompt, preview)
            }
            val page = result.action as? AgentAction.Draw ?: return null
            if (!connected() || page.canvas != null) return null
            // A completed response must agree with every stroke seen in the preview.
            val finalRows = page.drawing.strokes
            if (rows.indices.any { rows[it] != finalRows.getOrNull(it) }) return null
            for (i in rows.size until finalRows.size) strokes.add(finalRows[i].vector())
            strokes.takeIf { connected() }
        } finally {
            request = null
        }
    }

    companion object {
        /** Strictly one validated drawing, including for multimodal requests. */
        fun decode(raw: String): List<Stroke>? {
            if (raw.length !in 1..24000) return null
            return runCatching {
                    android.util.JsonReader(raw.reader()).use { input ->
                        val ink = InkDrawing.read(input) ?: return null
                        if (input.peek() != android.util.JsonToken.END_DOCUMENT) return null
                        ink.strokes.map { it.vector() }
                    }
                }
                .getOrNull()
        }

        private fun InkStroke.vector(): Stroke {
            val path = Path()
            val first = points.first()
            path.moveTo(first.x.toFloat(), first.y.toFloat())
            trace(path::cubicTo)
            if (closed) path.close()
            // Keep isolated dots visible to arc-length samplers, including at the page edge.
            if (points.all { it == first }) {
                path.lineTo(first.x + if (first.x == 100) -.001f else .001f, first.y.toFloat())
            }
            return Stroke(path, argb, 2f * nibRadius)
        }

        fun path(strokes: List<Stroke>): Path =
            Path().apply { for (stroke in strokes) addPath(stroke.path) }
    }
}
