package org.stypox.dicio.skills.fallback.ai_handoff

import android.content.Intent

/**
 * Describes one AI app the user may want to hand off to. [voiceIntent] is the app-specific route
 * into voice mode (a deep link or an exported activity); it is null when the app has none.
 *
 * TODO: the entries below are placeholders. Verify each route on a real phone before relying on
 *  it, e.g. `adb shell am start -a android.intent.action.VIEW -d "<uri>" <package>`, and fill in
 *  [voiceIntent] only for routes that actually land in voice mode.
 */
data class AiTarget(
    val label: String,
    val packageName: String,
    val voiceIntent: (() -> Intent)? = null,
)

object AiTargets {
    // TODO: make this user-configurable in settings (ordered list, first installed one wins)
    val all = listOf(
        AiTarget(label = "Claude", packageName = "com.anthropic.claude"),
        AiTarget(label = "DuckDuckGo", packageName = "com.duckduckgo.mobile.android"),
    )
}
