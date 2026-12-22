package org.stypox.dicio.skills.home_assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import org.stypox.dicio.R
import org.stypox.dicio.skills.home_assistant.HomeAssistantRegistry.Overview

/** Fork: the devices Assist may control, by area, each with what to say. */
@Composable
fun HomeAssistantDeviceList(overview: Overview, language: String, examples: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!overview.exposureKnown) {
            Text(
                stringResource(R.string.skill_home_assistant_exposure_unknown),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (overview.devices.isEmpty()) {
            Text(stringResource(R.string.skill_home_assistant_devices_none))
        }
        for (area in overview.areas) {
            Text(
                area ?: stringResource(R.string.skill_home_assistant_no_area),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            for (device in overview.devices.filter { it.area == area }) {
                Column(modifier = Modifier.padding(start = 8.dp)) {
                    Text(device.name, style = MaterialTheme.typography.bodyLarge)
                    val details = buildList {
                        add(HomeAssistantExamples.kind(device.domain, language))
                        HomeAssistantExamples.state(device, language)?.let { add(it) }
                        if (device.aliases.isNotEmpty()) {
                            add(stringResource(
                                R.string.ha_overview_aliases, device.aliases.joinToString(", ")
                            ))
                        }
                    }
                    Text(
                        details.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (examples) {
                        for (example in HomeAssistantExamples.forDevice(device, language)) {
                            Text(
                                "„$example“",
                                style = MaterialTheme.typography.bodySmall,
                                fontStyle = FontStyle.Italic,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Fork: "Befehle und Geräte" in the skill settings: what to say and what Assist can control. */
@Composable
fun HomeAssistantOverviewDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val language = ConfigurationCompat.getLocales(LocalConfiguration.current)[0]?.language ?: "en"
    var result by remember { mutableStateOf<HomeAssistantWebSocket.Result?>(null) }
    var loads by remember { mutableIntStateOf(0) }
    LaunchedEffect(loads) {
        result = null
        result = HomeAssistantInfo.loadOverview(context)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ha_overview_close)) }
        },
        dismissButton = {
            TextButton(onClick = { loads += 1 }) { Text(stringResource(R.string.ha_overview_refresh)) }
        },
        title = { Text(stringResource(R.string.pref_home_assistant_overview)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(
                    stringResource(R.string.ha_overview_commands),
                    style = MaterialTheme.typography.titleMedium,
                )
                for (example in HomeAssistantExamples.general(language)) {
                    Text("• $example", style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    stringResource(R.string.ha_overview_devices),
                    style = MaterialTheme.typography.titleMedium,
                )
                when (val r = result) {
                    null -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator()
                        Text(stringResource(R.string.ha_overview_loading))
                    }
                    is HomeAssistantWebSocket.Result.Ok -> HomeAssistantDeviceList(r.overview, language)
                    HomeAssistantWebSocket.Result.Unreachable ->
                        Text(stringResource(R.string.skill_home_assistant_unreachable))
                    HomeAssistantWebSocket.Result.Unauthorized ->
                        Text(stringResource(R.string.skill_home_assistant_bad_token))
                    is HomeAssistantWebSocket.Result.Error ->
                        Text(stringResource(R.string.skill_home_assistant_failed) + " (${r.message})")
                }
            }
        },
    )
}
