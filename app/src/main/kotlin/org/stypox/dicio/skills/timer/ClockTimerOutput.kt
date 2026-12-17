package org.stypox.dicio.skills.timer

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TimerOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.SkillOutput
import org.stypox.dicio.R
import org.stypox.dicio.io.graphical.Headline
import org.stypox.dicio.util.getString
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Fork: a timer that was handed to the Clock app. The bubble counts down by itself and, when the
 * Clock's notification can be read ([ClockTimerStateReader]), follows what happens there: pause,
 * resume, "+1 min", ringing and stop. A bubble only follows the Clock's timer once their end times
 * agree, so that an older bubble doesn't take over a newer timer.
 */
class ClockTimerSetOutput(
    private val durationMillis: Long,
    private val name: String?,
) : SkillOutput {
    private enum class Status { RUNNING, PAUSED, RINGING, DONE, STOPPED }

    // kept here and not in the composable, so that it survives the bubble scrolling out of view
    private var endElapsedRealtime by mutableLongStateOf(SystemClock.elapsedRealtime() + durationMillis)
    private var pausedRemaining by mutableLongStateOf(0L)
    private var totalMillis by mutableLongStateOf(durationMillis)
    private var status by mutableStateOf(Status.RUNNING)
    private var bound = false // the Clock's timer was recognized as this bubble's timer
    private var sawSeveral = false // several timers were running: must recognize it again
    private var goneSince: Long? = null // when the Clock first stopped showing this timer
    private var stoppedAt = 0L
    private var pausedBeforeStop = false

    override fun getSpeechOutput(ctx: SkillContext): String = formatStringWithName(
        ctx, name, durationMillis, R.string.skill_timer_set, R.string.skill_timer_set_name
    )

    @Composable
    override fun GraphicalOutput(ctx: SkillContext) {
        var remaining by remember { mutableLongStateOf(remainingMillis()) }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(Unit) {
            var lastSync = 0L
            // "stopped" can be a mistake (the Clock app's notification disappears for a moment while
            // it is opened): keep watching a little longer, in case the timer shows up again
            while (status != Status.DONE && !(status == Status.STOPPED &&
                    SystemClock.elapsedRealtime() - stoppedAt > STOPPED_WATCH_MILLIS)
            ) {
                val now = SystemClock.elapsedRealtime()
                // the Clock app hides its timer notifications while it is open, so they only tell
                // the truth while Dicio is in front
                if (now - lastSync >= SYNC_MILLIS &&
                    lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                ) {
                    lastSync = now
                    sync(ClockTimerStateReader.read(ctx.android), now)
                } else if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    goneSince = null // only count time spent looking at the notification
                }
                remaining = remainingMillis()
                if (remaining <= 0 && status == Status.RUNNING && !bound) {
                    status = Status.DONE // nothing to follow: the local countdown is all there is
                }
                delay(TICK_MILLIS)
            }
            remaining = remainingMillis()
        }
        val finished = status == Status.STOPPED || status == Status.DONE ||
            status == Status.RINGING || remaining <= 0
        val paused = status == Status.PAUSED

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(76.dp)) {
                    CircularProgressIndicator(
                        progress = {
                            if (status == Status.STOPPED) 0f
                            else (remaining.toFloat() / totalMillis).coerceIn(0f, 1f)
                        },
                        modifier = Modifier.size(76.dp),
                        strokeWidth = 6.dp,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Icon(
                        imageVector = when {
                            finished -> Icons.Default.TimerOff
                            paused -> Icons.Default.Pause
                            else -> Icons.Default.Timer
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Spacer(Modifier.width(20.dp))
                Column {
                    Text(
                        text = name ?: ctx.getString(R.string.skill_timer_clock_default_name),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        text = when {
                            status == Status.STOPPED ->
                                ctx.getString(R.string.skill_timer_clock_reset)
                            finished -> ctx.getString(R.string.skill_timer_clock_expired)
                            else -> formatClock(remaining)
                        },
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontFeatureSettings = "tnum", // digits keep their width while counting
                        ),
                        fontWeight = FontWeight.Medium,
                        color = if (finished) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                    )
                    if (!finished) {
                        Text(
                            text = if (paused) {
                                ctx.getString(R.string.skill_timer_clock_paused)
                            } else {
                                ctx.getString(
                                    R.string.skill_timer_clock_ends_at,
                                    LocalTime.now().plusNanos(remaining * 1_000_000).format(
                                        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
                                            .withLocale(ctx.locale)
                                    ),
                                )
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            OpenClockButton(ctx, Modifier.align(Alignment.End))
        }
    }

    private fun remainingMillis(): Long = when (status) {
        Status.PAUSED -> pausedRemaining
        Status.STOPPED, Status.DONE, Status.RINGING -> 0
        Status.RUNNING -> endElapsedRealtime - SystemClock.elapsedRealtime()
    }

    /** What this bubble's timer should end at by its own count, if it is still running. */
    private fun expectedEnd(now: Long): Long =
        if (status == Status.PAUSED || (status == Status.STOPPED && pausedBeforeStop)) {
            now + pausedRemaining
        } else {
            endElapsedRealtime
        }

    private fun matches(end: Long, now: Long) = kotlin.math.abs(end - expectedEnd(now)) < MATCH_MILLIS

    /** "+1 min" pressed (maybe several times) in the Clock app */
    private fun isMinutesLater(end: Long, now: Long): Boolean {
        val diff = end - expectedEnd(now)
        val minutes = (diff + 30_000) / 60_000
        return minutes in 1..MAX_ADDED_MINUTES && kotlin.math.abs(diff - minutes * 60_000) < MATCH_MILLIS
    }

    private fun sync(state: ClockTimerState, now: Long) {
        if (state !is ClockTimerState.NoTimer && !(state is ClockTimerState.Running ||
                state is ClockTimerState.Paused)) {
            // Several / Ringing / Unknown don't say that this timer is gone
            goneSince = null
        }
        when (state) {
            is ClockTimerState.Unknown -> {} // keep counting by ourselves
            is ClockTimerState.Several -> {
                if (bound) sawSeveral = true
                // the timer that ends first is shown: follow it if it is this one
                val end = state.firstEndElapsedRealtime ?: return
                if (status != Status.PAUSED &&
                    (matches(end, now) || (bound && isMinutesLater(end, now)))
                ) {
                    bound = true
                    status = Status.RUNNING
                    endElapsedRealtime = end
                    totalMillis = maxOf(totalMillis, end - now)
                }
            }
            is ClockTimerState.Running, is ClockTimerState.Paused -> {
                val end = if (state is ClockTimerState.Running) state.endElapsedRealtime
                    else now + (state as ClockTimerState.Paused).remainingMillis
                if (!bound || sawSeveral || status == Status.RINGING || status == Status.STOPPED) {
                    // (re)recognize the timer; after several timers or ringing, a different
                    // single timer left over means that this one was stopped
                    if (matches(end, now) || (bound && isMinutesLater(end, now))) {
                        goneSince = null
                        bound = true
                        sawSeveral = false
                    } else if (bound && sawSeveral && status != Status.STOPPED) {
                        gone(now)
                        return
                    } else if (status != Status.RINGING) {
                        return // someone else's timer, or ours isn't in the notification yet
                    }
                }
                goneSince = null
                if (state is ClockTimerState.Running) {
                    status = Status.RUNNING
                    endElapsedRealtime = state.endElapsedRealtime
                } else {
                    status = Status.PAUSED
                    pausedRemaining = end - now
                }
                // "+1 min" makes the timer longer than it was set
                totalMillis = maxOf(totalMillis, end - now)
            }
            is ClockTimerState.Ringing -> {
                if (bound && (!sawSeveral || expectedEnd(now) - now < MATCH_MILLIS)) {
                    status = Status.RINGING
                }
            }
            is ClockTimerState.NoTimer -> if (bound && status != Status.STOPPED) gone(now)
        }
    }

    /**
     * The Clock doesn't show this timer anymore. Wait a little before believing it: after the
     * Clock app was open, it takes a moment until it posts its notification again.
     */
    private fun gone(now: Long) {
        val since = goneSince ?: now.also { goneSince = it }
        if (now - since >= GONE_MILLIS) {
            finish(now)
        }
    }

    /** The Clock has no timer of ours anymore: did it ring, or was it reset before? */
    private fun finish(now: Long) {
        if (status == Status.RINGING || expectedEnd(now) - now < MATCH_MILLIS) {
            status = Status.DONE
        } else {
            pausedBeforeStop = status == Status.PAUSED
            stoppedAt = now
            status = Status.STOPPED
        }
    }

    private fun formatClock(millis: Long): String {
        val totalSeconds = (millis + 999) / 1000 // round up, like a countdown
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }
}

private const val TICK_MILLIS = 200L
private const val SYNC_MILLIS = 1000L
private const val MATCH_MILLIS = 5000L
private const val MAX_ADDED_MINUTES = 60L
private const val GONE_MILLIS = 4000L
private const val STOPPED_WATCH_MILLIS = 30_000L

/** Fork: the Clock app's timer list was opened (to query, stop or edit timers). */
class ClockTimersShownOutput(
    @param:StringRes private val message: Int,
) : SkillOutput {
    override fun getSpeechOutput(ctx: SkillContext): String = ctx.getString(message)

    @Composable
    override fun GraphicalOutput(ctx: SkillContext) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Headline(text = getSpeechOutput(ctx))
            OpenClockButton(ctx)
        }
    }
}

@Composable
private fun OpenClockButton(ctx: SkillContext, modifier: Modifier = Modifier) {
    FilledTonalButton(
        onClick = { ClockTimers.show(ctx.android) },
        modifier = modifier,
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(ctx.getString(R.string.skill_timer_open_clock))
    }
}
