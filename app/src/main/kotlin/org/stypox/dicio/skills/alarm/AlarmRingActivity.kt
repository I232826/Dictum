package org.stypox.dicio.skills.alarm

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.stypox.dicio.R
import org.stypox.dicio.settings.datastore.Theme
import org.stypox.dicio.ui.theme.AppTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Fork: the full-screen ringing alarm, also above the lock screen. */
class AlarmRingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, -1)
        setContent {
            AppTheme(theme = Theme.THEME_DARK) {
                val ringing by AlarmRepository.ringing.collectAsState()
                // turned off or snoozed elsewhere (notification, voice, timeout): close
                LaunchedEffect(ringing) { if (ringing != id) finish() }
                val entry = AlarmRepository.get(this, id)

                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = if (entry?.reminder == true) Icons.Default.NotificationsActive
                                else Icons.Default.Alarm,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(72.dp),
                        )
                        Spacer(Modifier.height(24.dp))
                        Text(
                            text = entry?.epochMillis?.let {
                                Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
                                    .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
                            } ?: "",
                            fontSize = 72.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = entry?.label ?: stringResource(
                                if (entry?.reminder == true) R.string.skill_alarm_reminder_name
                                else R.string.skill_alarm_default_name
                            ),
                            style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(64.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            FilledTonalButton(
                                onClick = { AlarmScheduler.snooze(this@AlarmRingActivity, id) },
                                modifier = Modifier.weight(1f).height(72.dp),
                            ) { Text(stringResource(R.string.skill_alarm_snooze), fontSize = 18.sp) }
                            Button(
                                onClick = { AlarmScheduler.dismiss(this@AlarmRingActivity, id) },
                                modifier = Modifier.weight(1f).height(72.dp),
                            ) { Text(stringResource(R.string.skill_alarm_off), fontSize = 18.sp) }
                        }
                    }
                }
            }
        }
    }
}
