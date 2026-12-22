package dev.mufasaxz.freefall.control

import android.app.Activity
import android.content.ActivityNotFoundException
import android.os.SystemClock

/** A request from Freefall Home without screen access. No accessibility service is required. */
class HomeRequest(
    private val activity: Activity,
    private val report: (String) -> Unit,
    private val sketch: ((android.graphics.Path) -> Unit)?,
    private val answer: (String) -> Unit,
    private val reviewRoutine: Boolean,
    private val review: (String, () -> Unit) -> Unit,
) {
    private var pending: (() -> Unit)? = null
    private var version = 0
    val busy get() = pending != null

    fun cancel() {
        version++
        pending?.invoke()
        pending = null
    }

    fun ask(text: String) = with(activity) {
        cancel()
        val session = ModelSession.tasks ?: return@with report(getString(R.string.control_model_setup))
        if (!promptUnlocked() || !text.isVisibleValue(MAX_GOAL) || !session.config.isValid ||
            parseCommand(text) == Command.Stop || !standaloneMessage(text)) {
            return@with report(getString(R.string.model_refused))
        }
        val turn = AgentTurn(text, null, emptyList(), emptyList(), standalone = true, artOnly = sketch != null)
        val stopRequest: () -> Unit
        val request: () -> PlannerResult
        if (session.config.isRealtime) {
            val channel = session.connectRealtime()
            stopRequest = channel::close
            request = { channel.use { it.next(turn) } }
        } else {
            val client = session.newRequest()
            stopRequest = client::cancel
            request = { client.next(turn) }
        }
        pending = stopRequest
        report(getString(R.string.model_pending, session.config.model))
        kotlin.concurrent.thread(name = "Blu request") {
            val result = runCatching { if (ModelSession.tasks === session) request() else null }.getOrNull()
            runOnUiThread {
                if (pending !== stopRequest) return@runOnUiThread
                pending = null
                if (!hasWindowFocus() || !promptUnlocked() || ModelSession.tasks !== session || result == null) {
                    report(getString(R.string.model_cancelled))
                    return@runOnUiThread
                }
                showReply(text, session, result)
            }
        }
        Unit
    }

    // Only a named, built-in destination can be offered without screen controls.
    private fun AgentAction.Open.destination(text: String): Destination? {
        if (target != null) return null
        return Destination.entries.singleOrNull { page ->
            val labels = listOf(page.title, page.chineseName) + page.aliases
            (page.name.equals(app, true) || labels.any { it.equals(app, true) }) &&
                (labels.any(text::mentions) || text.contains(page.chineseName))
        }
    }

    private fun Activity.showReply(text: String, session: ModelSession, result: PlannerResult) {
        val action = result.action
        val problem = result.problem()
        val cost = session.usage(this, result.usage)
        if (problem != null) {
            report(getString(R.string.model_with_cost, getString(problem), cost))
            return
        }
        // A sketch request has no navigation, screen or app capability. Only validated
        // strokes on the 100 x 100 drawing surface are accepted from the model.
        if (sketch != null) {
            if (action !is AgentAction.Draw || action.canvas != null) {
                report(getString(R.string.model_format))
                return
            }
            val path = android.graphics.Path()
            for (stroke in action.drawing.strokes) {
                val point = stroke.points.first()
                path.moveTo(point.x.toFloat(), point.y.toFloat())
                stroke.trace(path::cubicTo)
            }
            sketch.invoke(path)
            return
        }
        val search = (action as? AgentAction.Search)?.request
        val permission = search?.agentDecision(text)
        val destination = when (action) {
            is AgentAction.Open -> action.destination(text)
            is AgentAction.Search -> search.takeIf { permission == Decision.DIRECT || permission == Decision.REVIEW }
            else -> null
        }
        if (destination == null) {
            if (action is AgentAction.Answer && isValidAnswer(action, null)) return answer(action.text)
            report(when {
                action == AgentAction.Inspect -> getString(R.string.agent_needs_screen)
                action == AgentAction.Blocked -> getString(R.string.agent_declined)
                else -> getString(R.string.model_with_cost, getString(R.string.model_format), cost)
            })
            return
        }
        val name = destination.displayName(this)
        val preview = if (destination is WebSearch) getString(R.string.web_search, name, destination.query)
            else getString(R.string.handoff_question, name)
        val shown = SystemClock.elapsedRealtime()
        val token = version
        fun launch() {
            if (token == version && promptUnlocked() && !isFinishing && !isDestroyed &&
                ModelSession.tasks === session && SystemClock.elapsedRealtime() - shown in 0 until Session.LIFETIME_MS) {
                try {
                    startActivity(destination.intent(this))
                    report(getString(R.string.handoff_result))
                } catch (_: ActivityNotFoundException) {
                    report(getString(R.string.handoff_unavailable, name))
                } catch (_: SecurityException) {
                    report(getString(R.string.handoff_blocked))
                }
            } else report(getString(R.string.preview_expired))
        }
        if (!reviewRoutine && (permission == Decision.DIRECT || destination is Destination)) launch()
        else review(getString(R.string.model_with_cost, preview, cost), ::launch)
    }
}
