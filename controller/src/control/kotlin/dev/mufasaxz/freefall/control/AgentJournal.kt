package dev.mufasaxz.freefall.control

// History distinguishes an accepted gesture from a verified result.
internal class AgentJournal(private val goal: String = "", private val log: (String) -> Unit = {}) {
    private val events = mutableListOf<String>()
    private val attempts = mutableSetOf<Pair<Int, AgentAction>>()
    private var lastSelection: String? = null
    private val switched = mutableMapOf<Pair<String, String>, Boolean>()
    private val typed = mutableMapOf<List<String>, Boolean>()
    private val moves = mutableListOf<Triple<Int, String, Boolean>>()
    private var waits = 0
    private var failures = 0
    var feedback: String? = null
        private set
    var progressed = false
        private set
    var turns = 0
        private set

    val history get() = events.takeLast(AGENT_HISTORY_LIMIT)

    // An app can open on a requested tab without needing a tap.
    fun rememberSelection(screen: AgentScreen, goal: String, applications: List<String> = emptyList()) {
        if (!progressed && applications.isNotEmpty() && applications.none { it.equals(screen.app, true) }) return
        val selected = screen.items.filter {
            it.target.selected && !it.target.editor && it.target.label == it.label && goal.mentions(it.label)
        }.map { it.label }.distinct().singleOrNull()
        val state = selected?.let { "Observed ${screen.app} with $it selected" }
        if (state != null && state != lastSelection) events.add(state)
        lastSelection = state
    }

    fun nextTurn(): Boolean {
        if (turns == AGENT_TURN_LIMIT) return false
        turns++
        return true
    }

    fun begin(screen: AgentScreen?, action: AgentAction): Boolean {
        if (action == AgentAction.Wait) return ++waits <= 3
        val step = when (action) {
            is AgentAction.Tap -> AgentAction.Tap(action.id)
            is AgentAction.Open -> AgentAction.Open(action.app)
            is AgentAction.DefaultApp -> AgentAction.DefaultApp(action.handler)
            else -> action
        }
        if (screen != null && !goal.wantsRepeats() && undoes(screen, action)) return false
        return attempts.add((screen?.fingerprint() ?: 0) to step)
    }

    // A ticking clock gives the page a new fingerprint. It must not let the same switch flip back, the same
    // message go out twice or the same list move up and down for ever.
    private fun undoes(screen: AgentScreen, action: AgentAction): Boolean {
        val app = screen.source.packageName
        val move = when (action) {
            is AgentAction.Scroll -> action.direction to action.id
            is AgentAction.Swipe -> action.direction.opposite() to action.id
            else -> null
        }
        if (move != null) {
            val (direction, id) = move
            val vertical = direction == ScrollDirection.UP || direction == ScrollDirection.DOWN
            val next = Triple(screen.source.windowId, id?.let(screen::item)?.label.orEmpty() + vertical,
                direction == ScrollDirection.DOWN || direction == ScrollDirection.RIGHT)
            if (moves.lastOrNull()?.let { it.first == next.first && it.second == next.second } == false) moves.clear()
            val turnsBack = (moves + next).zipWithNext().count { (a, b) -> a.third != b.third }
            if (turnsBack < 2) moves += next
            return turnsBack >= 2
        }
        moves.clear()
        when (action) {
            is AgentAction.Tap -> {
                val row = screen.item(action.id) ?: return false
                if (sends.containsMatchIn(row.label)) typed.keys.filter { it[0] == app }.forEach { typed[it] = true }
                val now = row.target.checked ?: return false
                if (screen.items.count { it.label == row.label && it.target.checked != null } != 1) return false
                val before = switched.getOrPut(app to row.label) { now }
                return before != now
            }
            AgentAction.Submit -> typed.keys.filter { it[0] == app }.forEach { typed[it] = true }
            is AgentAction.Type -> {
                val field = listOf(app, screen.item(action.id)?.label.orEmpty(), action.text.trim())
                if (typed[field] == true) return true
                typed[field] = action.submit
            }
            else -> Unit
        }
        return false
    }

    fun observed(summary: String, result: String) {
        log("verified=true screen_changed=true turn=$turns")
        progressed = true
        events.add("$summary → $result")
        feedback = null
        failures = 0
        waits = 0
    }

    fun accepted(summary: String) {
        log("verified=false screen_changed=false turn=$turns")
        events.add("$summary → accepted, no visible label changed")
    }

    fun retry(issue: String): Boolean {
        feedback = issue
        return ++failures <= 2
    }
}

private val sends = Regex("""(?i)^(?:send|post|submit|reply|publish|भेजें|भेजो)(?![\p{L}\p{M}])""")
private val repeats = Regex("""(?i)\b(?:again|twice|repeat|restart|reset|\d+ (?:times|baar)|(?:two|three|four|five) times|do baar|scroll|swipe|(?:off|on) (?:and|then|and then) (?:back )?(?:on|off))\b|बार|फिर""")

private fun String.wantsRepeats() = repeats.containsMatchIn(this)

private fun ScrollDirection.opposite() = when (this) {
    ScrollDirection.UP -> ScrollDirection.DOWN
    ScrollDirection.DOWN -> ScrollDirection.UP
    ScrollDirection.LEFT -> ScrollDirection.RIGHT
    ScrollDirection.RIGHT -> ScrollDirection.LEFT
}
