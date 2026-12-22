package dev.mufasaxz.freefall.muse.core.link

import kotlinx.serialization.json.*

/** The local dispatcher owns every action. A paired account cannot drive the phone by itself. */
object GadgetTools {
    val commands = buildJsonObject {
        put("device.guide", buildJsonObject {
            put("description", "How Freefall handles voice requests.")
            put("required", buildJsonObject {})
            put("optional", buildJsonObject {})
            put("timeout_ms", 5000)
        })
    }
}

object DeviceGuide {
    const val text = "Freefall uses the user's own transcript to perform phone tasks locally. Answer questions in the user's language. Never claim to have operated this phone. You cannot inspect or control its screen."
}
