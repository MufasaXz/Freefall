package dev.mufasaxz.freefall.control

import android.content.Context
import android.content.Intent
import java.time.Instant
import java.util.Locale

/** Entry points for Freefall. Goals never arrive via exported intents. */
object BluControl {
    // Both recognizers and live calls run on the main thread. The host yields
    // its hotword microphone while another input owns an active request.
    private val captures = mutableSetOf<Any>()
    // Installed by the host. Called only on a user-initiated, foreground mic tap.
    interface TapListener {
        fun ready()
        fun level(strength: Float)
        fun processing()
        fun finish(text: String?, error: String)
    }
    var accessGuide: ((android.app.Activity) -> Unit)? = null
    var startTap: ((TapListener) -> (() -> Unit))? = null
    var microphoneChanged: ((Boolean) -> Unit)? = null
    val usingMicrophone get() = captures.isNotEmpty()

    internal fun capture(owner: Any, active: Boolean) {
        val wasActive = usingMicrophone
        if (active) captures.add(owner) else captures.remove(owner)
        if (wasActive != usingMicrophone) microphoneChanged?.invoke(usingMicrophone)
    }

    fun setCharacter(id: String) {
        SpokenAudio.character = SpokenAudio.Character.of(id)
        NeuralCore.chosen = SpokenAudio.character == SpokenAudio.Character.ULTRON
    }

    fun setEnglish(indian: Boolean) {
        VoicePreference.language = if (indian) requireNotNull(SpeechLanguage.parse("en-IN"))
            else SpeechLanguage.ENGLISH
    }

    fun home(context: Context) = Intent().setClassName(context.packageName, "dev.mufasaxz.freefall.Main")
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    /** Call once at start, before saved providers are restored. */
    fun prepare(context: Context) = context.applyAgentMode()
    fun agentMode(context: Context) = context.agentMode
    fun setAgentMode(context: Context, on: Boolean) { context.agentMode = on }
    fun screenshots(context: Context) = context.sharesScreenshots
    fun setScreenshots(context: Context, on: Boolean) { context.sharesScreenshots = on }
    fun setKeepListening(context: Context, on: Boolean) {
        context.followUpVoiceEnabled = on
        if (!on) ControlService.connected?.turnOffVoiceFollowUp()
    }
    /** The connected model and its list of other models. */
    fun models(context: Context) = Intent(context, ModelSettings::class.java)
    fun moreProviders(context: Context) = models(context).setAction("dev.mufasaxz.freefall.control.CHOOSE_PROVIDER")
    /** Live voice and screen, only for an OpenAI key that supports it. */
    fun live(context: Context) = Intent(context, LiveSettings::class.java)
        .takeIf { ModelSession.current?.config?.supportsLiveVideo == true }
    val modelName get() = ModelSession.tasks?.config?.model
    val keyModelName get() = ModelSession.current?.config?.model
    private fun name(session: ModelSession?) = when (session?.takeIf { it.homeRequests || it.config.account != null || it.config.provider.router && it.config.isValid }?.config?.provider) {
        ModelProvider.CHATGPT -> "ChatGPT"
        ModelProvider.AGENTROUTER -> "AgentRouter"
        ModelProvider.NVIDIA -> "NVIDIA"
        ModelProvider.GEMINI -> "Gemini"
        ModelProvider.OPENAI -> "OpenAI"
        else -> null
    }
    val accountName get() = name(ModelSession.current)
    /** Other connected providers. Blu moves to one of these when the first one fails. */
    val standbyNames get() = ModelSession.standby.mapNotNull(::name)
    private fun standby(name: String) = ModelSession.standby.firstOrNull { name(it) == name }
    fun standbyModel(name: String) = standby(name)?.config?.model
    fun useFirst(name: String) { standby(name)?.let(ModelSession::connect) }
    fun disconnect(name: String) { standby(name)?.let(ModelSession::drop) }
    /** Everyone who would receive the screen, for the question that asks about it. */
    val readerNames get() = (listOfNotNull(accountName ?: modelName) + standbyNames).distinct().joinToString(" and ")
    val museReady get() = ModelSession.tasks?.config?.provider == ModelProvider.MUSE
    fun muse(send: (suspend (String) -> String?)?, controls: Boolean = false) = ModelSession.useMuse(send, controls)
    fun chatGpt(context: Context) = Intent(context, ModelSettings::class.java).setAction("dev.mufasaxz.freefall.control.CHATGPT_LOGIN")
    fun forgetProvider() { ModelSession.current?.let(ModelSession::drop) }
    val connected get() = ControlService.connected != null
    val busy get() = ControlService.connected?.busy == true || LiveCallService.active
    fun cancellation(): (() -> Unit)? = ControlService.connected?.cancellation()
    val floating get() = ControlService.connected?.showing == true
    val overlayService: android.accessibilityservice.AccessibilityService?
        get() = ControlService.connected?.takeIf { it.promptUnlocked() }
    var privatePrompt: ((String) -> Boolean)? = null
    var localRequest: ((String, Boolean) -> Boolean)? = null

    fun toggle(activity: android.app.Activity) {
        val service = ControlService.connected ?: return activity.accessSettings()
        if (!activity.promptUnlocked()) return
        setFloating(!service.showing)
    }

    /** Hides the floating button while it is drawn as a pointer, and says where it was. */
    fun disguise(active: Boolean) = ControlService.connected?.disguise(active)

    fun setFloating(show: Boolean) {
        val service = ControlService.connected ?: return
        if (!service.promptUnlocked() || service.showing == show) return
        if (show) service.showHandle() else service.hide()
    }

    fun stop() {
        ControlService.connected?.hide()
        LiveCallService.stop()
    }

    /** Whether the connected model may read the controls of the app in front. */
    fun readsScreen(context: Context) = context.screenReaderAllowed() && context.standbyReadersAllowed()
    fun allowScreen(context: Context) = context.allowAllReaders()

    fun submit(text: String): Boolean {
        val service = ControlService.connected ?: return false
        if (text.isBlank() || text.length > 512 || text.any { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() } ||
            !service.promptUnlocked() || LiveCallService.active || service.busy) return false
        return service.startGoal(text)
    }
}

/** Pure phone tools also work on the older releases supported by Freefall. */
fun phoneAnswer(context: Context, text: String): String? = deviceAnswer(context, text)

/** A title and what to open, for requests that need nothing more than the right screen. */
fun phoneShortcut(context: Context, text: String): Pair<String, Intent>? {
    val saved = PersonalPhrases(context)[text]
    val task = saved
        ?: ((parseCommand(text) as? Command.Launch)?.destination?.takeIf {
            it is MapSearch || it is CalendarDay || it is Destination && it.isSettingsPage
        })
        ?: return null
    val intent = runCatching { task.intent(context) }.getOrNull() ?: return null
    return if (intent.resolveActivity(context.packageManager) == null) null else task.title to intent
}

fun localAnswer(text: String): String? = calculate(text) ?: convertUnits(text)
    ?: worldClockAnswer(text, Instant.now(), Locale.getDefault())
