package dev.mufasaxz.freefall.control

import android.graphics.Path
import android.os.SystemClock
import androidx.annotation.WorkerThread
import java.util.concurrent.TimeUnit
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
    private val started = AtomicBoolean()
    @Volatile private var request: PlannerClient? = null
    @Volatile private var cancelled = false

    /** Why the last model gave no drawing, in a few plain words. */
    @Volatile var problem: String? = null
        private set

    fun cancel() {
        cancelled = true
        request?.cancel()
    }

    /**
     * Calls [preview] on this worker with the complete rows so far. A later try replaces them.
     *
     * A small or busy model can stall, stop early or return a few loose lines. Each try has a time
     * limit, a drawing that was cut short keeps its finished strokes, and anything [accept] turns
     * down moves on to the next connected model. The fullest page wins if none is accepted.
     */
    @WorkerThread
    fun draw(
        prompt: String,
        accept: (List<Stroke>) -> Boolean = { true },
        preview: ((List<Stroke>) -> Unit)? = null,
    ): List<Stroke>? {
        val first = session ?: return null
        if (!started.compareAndSet(false, true) || cancelled || !ModelSession.held(first)) return null
        val subject = prompt.trim()
        val goal = "Draw $subject"
        if (subject.isEmpty() || !standaloneMessage(goal)) return null
        val turn =
            AgentTurn(goal, null, emptyList(), emptyList(), standalone = true, artOnly = true)
        val until = SystemClock.elapsedRealtime() + TOTAL_MS
        val tried = mutableSetOf<Pair<ModelSession, Boolean>>()
        var best: List<Stroke>? = null
        while (!cancelled && tried.size < 4 && SystemClock.elapsedRealtime() < until) {
            // The strongest model of every provider first, then the quick ones behind them.
            val models = ModelSession.choices()
            val waiting =
                (models.map { it to (it.artModel != null) } +
                        models.filter { it.artModel != null }.map { it to false })
                    .filterNot { it in tried }
            val next = waiting.firstOrNull() ?: break
            tried.add(next)
            val model = next.first
            val rows = attempt(model, next.second, turn, waiting.size > 1, preview)
            // The request itself may have moved on to another provider.
            model.following().takeIf { it !== model }?.let { tried.add(it to false) }
            if (cancelled) return null
            if (rows != null && accept(rows)) return rows
            if (rows != null && rows.size > (best?.size ?: 0)) best = rows
        }
        return best?.takeUnless { cancelled }
    }

    private fun attempt(
        model: ModelSession,
        strong: Boolean,
        turn: AgentTurn,
        alternatives: Boolean,
        preview: ((List<Stroke>) -> Unit)?,
    ): List<Stroke>? {
        fun live() = !cancelled && ModelSession.held(model)
        val rows = java.util.Collections.synchronizedList(mutableListOf<InkStroke>())
        val strokes = mutableListOf<Stroke>()
        val stream = LooseInk { chunk ->
            if (live()) {
                rows.addAll(chunk)
                chunk.mapTo(strokes) { it.vector() }
                preview?.invoke(strokes.toList())
            }
        }
        val client = model.newRequest(drawing = strong)
        request = client
        val limits =
            listOf(
                clock.schedule(
                    { if (rows.isEmpty()) client.cancel() },
                    if (alternatives) FIRST_LINE_MS else PAGE_MS,
                    TimeUnit.MILLISECONDS,
                ),
                clock.schedule({ client.cancel() }, PAGE_MS, TimeUnit.MILLISECONDS),
            )
        try {
            if (!live()) return null
            val result = client.next(turn, stream::feed)
            if (!live()) return null
            val page = result.action as? AgentAction.Draw
            val name = with(Quota) { model.following().label() }
            problem = when (val error = result.error) {
                null, PlannerError.INVALID_REPLY, PlannerError.OUTPUT_LIMIT -> "$name didn’t send a usable drawing"
                PlannerError.CANCELLED -> "$name took too long"
                else -> "$name ${Quota.reason(error, false)}"
            }
            // A completed response must agree with every stroke seen in the preview.
            val final = page?.takeIf { it.canvas == null }?.drawing?.strokes
            if (final != null && rows.indices.none { rows[it] != final.getOrNull(it) }) {
                for (i in rows.size until final.size) strokes.add(final[i].vector())
                return strokes
            }
            return strokes.takeIf { result.action == null && it.size >= KEEP }
        } finally {
            limits.forEach { it.cancel(false) }
            request = null
        }
    }

    companion object {
        private const val FIRST_LINE_MS = 25_000L
        private const val PAGE_MS = 75_000L
        private const val TOTAL_MS = 100_000L
        // Enough finished strokes to be a picture when the connection drops part way.
        private const val KEEP = 8
        private val clock =
            java.util.concurrent.ScheduledThreadPoolExecutor(1).apply { removeOnCancelPolicy = true }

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
