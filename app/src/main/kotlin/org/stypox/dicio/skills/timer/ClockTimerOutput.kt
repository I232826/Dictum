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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
 * Fork: a timer that was handed to the Clock app. The bubble counts down locally from the moment
 * it was set; changes made later in the Clock app (pause, +1 min, stop) are not reflected here.
 */
class ClockTimerSetOutput(
    private val durationMillis: Long,
    private val name: String?,
) : SkillOutput {
    private val endElapsedRealtime = SystemClock.elapsedRealtime() + durationMillis
    private val endTime: LocalTime = LocalTime.now().plusNanos(durationMillis * 1_000_000)

    override fun getSpeechOutput(ctx: SkillContext): String = formatStringWithName(
        ctx, name, durationMillis, R.string.skill_timer_set, R.string.skill_timer_set_name
    )

    @Composable
    override fun GraphicalOutput(ctx: SkillContext) {
        var remaining by remember { mutableLongStateOf(remainingMillis()) }
        LaunchedEffect(Unit) {
            while (remaining > 0) {
                delay(200)
                remaining = remainingMillis()
            }
        }
        val expired = remaining <= 0

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(76.dp)) {
                    CircularProgressIndicator(
                        progress = { (remaining.toFloat() / durationMillis).coerceIn(0f, 1f) },
                        modifier = Modifier.size(76.dp),
                        strokeWidth = 6.dp,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Icon(
                        imageVector = if (expired) Icons.Default.TimerOff else Icons.Default.Timer,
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
                        text = if (expired) {
                            ctx.getString(R.string.skill_timer_clock_expired)
                        } else {
                            formatClock(remaining)
                        },
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontFeatureSettings = "tnum", // digits keep their width while counting
                        ),
                        fontWeight = FontWeight.Medium,
                        color = if (expired) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = ctx.getString(
                            R.string.skill_timer_clock_ends_at,
                            endTime.format(
                                DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
                                    .withLocale(ctx.locale)
                            ),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            OpenClockButton(ctx, Modifier.align(Alignment.End))
        }
    }

    private fun remainingMillis(): Long = endElapsedRealtime - SystemClock.elapsedRealtime()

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
