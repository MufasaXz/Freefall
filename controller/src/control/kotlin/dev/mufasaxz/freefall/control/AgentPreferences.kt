package dev.mufasaxz.freefall.control

import android.content.Context
import android.os.Build
import androidx.core.content.edit

internal var Context.followUpVoiceEnabled: Boolean
    get() = getSharedPreferences("control_options", Context.MODE_PRIVATE).getBoolean("follow_up_voice", true)
    set(value) = getSharedPreferences("control_options", Context.MODE_PRIVATE).edit {
        putBoolean("follow_up_voice", value)
    }

internal val PlannerConfig.supportsVision: Boolean
    get() = Build.VERSION.SDK_INT >= 34 && !phone && provider != ModelProvider.MUSE && provider != ModelProvider.DEEPSEEK

internal val PlannerConfig.isRealtime: Boolean
    get() = account == null && provider.isRealtime(model)

internal val PlannerConfig.supportsLiveVideo: Boolean
    get() = provider == ModelProvider.OPENAI && account == null && isValid && !isRealtime

internal val PlannerConfig.supportsEarlyPlanning: Boolean
    get() = provider == ModelProvider.CHATGPT && account != null && isValid

internal fun ModelProvider.isRealtime(model: String) = when (this) {
    ModelProvider.OPENAI -> model.startsWith("gpt-realtime")
    ModelProvider.CUSTOM -> model.startsWith("gpt-realtime") ||
        model.startsWith("realtime/") && model.removePrefix("realtime/").validModelId()
    else -> false
}

// A different account can use the same model ID. Keep consent in this session.
internal enum class ScreenAccess { GOAL, CONTROLS, IMAGES }

/** The host's own "review each action" switch. */
internal val Context.reviewsActions: Boolean
    get() = getSharedPreferences("setup", Context.MODE_PRIVATE).getBoolean("review", false)

/** Names the connection a person allowed to read screens, without keeping its key. */
private val PlannerConfig.reader: String
    get() {
        val source = "$provider|$baseUrl|$token".toByteArray()
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(source)
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

/** Applies the earlier choice after a restart. Another provider or key has to be allowed again. */
internal fun Context.screenReaderAllowed(): Boolean {
    if (agentScreenAccess) return true
    val config = ModelSession.tasks?.config ?: return false
    if (config.reader !in screenReaders) return false
    agentScreenAccess = true
    return true
}

private val Context.screenReaders: Set<String>
    get() = getSharedPreferences("control_options", Context.MODE_PRIVATE)
        .getStringSet("screen_readers", null).orEmpty().toSet()

/** The same choice for the providers Blu can switch to. True when none of them still has to be asked about. */
internal fun Context.standbyReadersAllowed(): Boolean {
    val kept = screenReaders
    for (session in ModelSession.standby) {
        if (session.access == ScreenAccess.GOAL && session.config.reader in kept) session.access = ScreenAccess.CONTROLS
    }
    return ModelSession.standby.none { it.access == ScreenAccess.GOAL }
}

internal fun Context.allowAllReaders() {
    agentScreenAccess = true
    for (session in ModelSession.standby) if (session.access == ScreenAccess.GOAL) session.access = ScreenAccess.CONTROLS
    val names = ModelSession.standby.map { it.config.reader }
    getSharedPreferences("control_options", Context.MODE_PRIVATE).edit {
        putStringSet("screen_readers", screenReaders + names)
    }
}

internal var Context.agentScreenAccess: Boolean
    get() = (ModelSession.tasks?.access ?: ScreenAccess.GOAL) != ScreenAccess.GOAL
    set(value) {
        val session = ModelSession.tasks ?: return
        session.access = if (value) ScreenAccess.CONTROLS else ScreenAccess.GOAL
        if (!value) ModelSession.standby.forEach { it.access = ScreenAccess.GOAL }
        getSharedPreferences("control_options", Context.MODE_PRIVATE).edit {
            if (value) putStringSet("screen_readers", screenReaders + session.config.reader)
            else remove("screen_readers")
        }
        if (!value) {
            session.earlyPlanning = false
            session.live = false
            session.cancelRealtime()
        }
    }

private val Context.control get() = getSharedPreferences("control_options", Context.MODE_PRIVATE)

/** The one switch for letting connected models read the app on screen. On until someone turns it off. */
internal var Context.agentMode: Boolean
    get() = control.getBoolean("agent_mode", true)
    set(value) {
        control.edit { putBoolean("agent_mode", value) }
        if (!value) agentScreenAccess = false
        applyAgentMode()
    }

/** Adds screen images to what agent mode shares, for models that accept them. */
internal var Context.sharesScreenshots: Boolean
    get() = control.getBoolean("screenshots", false)
    set(value) {
        control.edit { putBoolean("screenshots", value) }
        applyAgentMode()
    }

internal fun Context.applyAgentMode() = ModelSession.share(when {
    !agentMode -> ScreenAccess.GOAL
    sharesScreenshots -> ScreenAccess.IMAGES
    else -> ScreenAccess.CONTROLS
})

internal var Context.earlyPlanning: Boolean
    get() = ModelSession.tasks?.earlyPlanning == true && quickNavigation
    set(value) {
        ModelSession.tasks?.earlyPlanning = value && quickNavigation
    }

internal var Context.agentLive: Boolean
    get() = ModelSession.tasks?.let { it.live && it.access != ScreenAccess.GOAL && it.config.isRealtime } == true
    set(value) {
        val session = ModelSession.tasks ?: return
        if (!value && session.live) session.cancelRealtime()
        session.live = value && session.access != ScreenAccess.GOAL && session.config.isRealtime
    }

internal var Context.agentVision: Boolean
    get() = ModelSession.tasks?.access == ScreenAccess.IMAGES
    set(value) {
        val session = ModelSession.tasks ?: return
        if (session.access == ScreenAccess.GOAL) return
        if (!value && session.access == ScreenAccess.IMAGES) session.cancelRealtime()
        session.access = if (value && session.config.supportsVision) ScreenAccess.IMAGES else ScreenAccess.CONTROLS
    }
