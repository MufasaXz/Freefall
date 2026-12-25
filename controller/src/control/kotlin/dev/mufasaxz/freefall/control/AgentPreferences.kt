package dev.mufasaxz.freefall.control

import android.content.Context
import android.os.Build
import androidx.core.content.edit

internal var Context.followUpVoiceEnabled: Boolean
    get() = getSharedPreferences("control_options", Context.MODE_PRIVATE).getBoolean("follow_up_voice", false)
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
    val kept = getSharedPreferences("control_options", Context.MODE_PRIVATE).getString("screen_reader", null)
    if (kept != config.reader) return false
    agentScreenAccess = true
    return true
}

internal var Context.agentScreenAccess: Boolean
    get() = (ModelSession.tasks?.access ?: ScreenAccess.GOAL) != ScreenAccess.GOAL
    set(value) {
        val session = ModelSession.tasks ?: return
        session.access = if (value) ScreenAccess.CONTROLS else ScreenAccess.GOAL
        getSharedPreferences("control_options", Context.MODE_PRIVATE).edit {
            if (value) putString("screen_reader", session.config.reader) else remove("screen_reader")
        }
        if (!value) {
            session.earlyPlanning = false
            session.live = false
            session.cancelRealtime()
        }
    }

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
