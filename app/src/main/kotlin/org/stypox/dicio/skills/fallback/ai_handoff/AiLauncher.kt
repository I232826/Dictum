package org.stypox.dicio.skills.fallback.ai_handoff

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * Opens an AI app using a chain of routes, from most to least specific, so the feature always does
 * something sensible even when an app has no voice-mode entry point:
 *  1. the target's own voice-mode intent, if one is known
 *  2. a plain launch of the app
 *
 * The system assistant route (ACTION_ASSIST / VOICE_COMMAND) is deliberately NOT used: this app is
 * itself the default assistant, so that intent would just resolve back to us.
 *
 * No user text is passed to the other app: the user's request stays on the device.
 */
object AiLauncher {
    enum class Route { VOICE_INTENT, PLAIN_LAUNCH, FAILED }

    fun installedTarget(context: Context): AiTarget? =
        AiTargets.all.firstOrNull {
            context.packageManager.getLaunchIntentForPackage(it.packageName) != null
        }

    fun launch(context: Context, target: AiTarget): Route {
        val pm = context.packageManager

        target.voiceIntent?.invoke()?.let { intent ->
            intent.setPackage(target.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStart(context, pm, intent)) return Route.VOICE_INTENT
        }

        pm.getLaunchIntentForPackage(target.packageName)?.let { intent ->
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStart(context, pm, intent)) return Route.PLAIN_LAUNCH
        }
        return Route.FAILED
    }

    private fun tryStart(context: Context, pm: PackageManager, intent: Intent): Boolean =
        try {
            if (intent.resolveActivity(pm) == null) false
            else { context.startActivity(intent); true }
        } catch (_: Exception) {
            false
        }
}
