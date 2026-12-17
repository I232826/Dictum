package org.stypox.dicio.ui.about

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AltRoute
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.stypox.dicio.R
import org.stypox.dicio.util.ShareUtils

/**
 * Fork: credits and licences of what the fork adds. CC BY 4.0 (Parakeet) asks for the creators,
 * the licence and a note about changes; MIT and Apache-2.0 (bundled models and libraries) ask for
 * their licence texts, which are shipped in `assets/licenses`. GPL-3.0 asks for a notice that this
 * is a modified version.
 */
private data class Credit(
    @StringRes val title: Int,
    @StringRes val summary: Int,
    @StringRes val details: Int,
    val icon: ImageVector,
    val link: String,
    /** full licence text in assets/licenses, if the licence requires shipping it */
    val licenseAsset: String?,
)

private val CREDITS = listOf(
    Credit(
        title = R.string.about_credit_fork_title,
        summary = R.string.about_credit_fork_summary,
        details = R.string.about_credit_fork_details,
        icon = Icons.AutoMirrored.Filled.AltRoute,
        link = "https://github.com/Stypox/dicio-android",
        licenseAsset = null,
    ),
    Credit(
        title = R.string.about_credit_parakeet_title,
        summary = R.string.about_credit_parakeet_summary,
        details = R.string.about_credit_parakeet_details,
        icon = Icons.Default.Hearing,
        link = "https://creativecommons.org/licenses/by/4.0/",
        licenseAsset = null, // CC BY 4.0 only asks for a link to the licence
    ),
    Credit(
        title = R.string.about_credit_silero_title,
        summary = R.string.about_credit_silero_summary,
        details = R.string.about_credit_silero_details,
        icon = Icons.Default.GraphicEq,
        link = "https://github.com/snakers4/silero-vad",
        licenseAsset = "silero-vad-mit.txt",
    ),
    Credit(
        title = R.string.about_credit_kws_title,
        summary = R.string.about_credit_kws_summary,
        details = R.string.about_credit_kws_details,
        icon = Icons.Default.RecordVoiceOver,
        link = "https://github.com/k2-fsa/sherpa-onnx/releases/tag/kws-models",
        licenseAsset = "apache-2.0.txt",
    ),
    Credit(
        title = R.string.about_credit_sherpa_title,
        summary = R.string.about_credit_sherpa_summary,
        details = R.string.about_credit_sherpa_details,
        icon = Icons.Default.Memory,
        link = "https://github.com/k2-fsa/sherpa-onnx",
        licenseAsset = "apache-2.0.txt",
    ),
    Credit(
        title = R.string.about_credit_onnxruntime_title,
        summary = R.string.about_credit_onnxruntime_summary,
        details = R.string.about_credit_onnxruntime_details,
        icon = Icons.Default.Memory,
        link = "https://github.com/microsoft/onnxruntime",
        licenseAsset = "onnxruntime-mit.txt",
    ),
)

private val SOFT_LINE_BREAK = Regex("(?<=\\S)[ \\t]*\\n[ \\t]*(?=\\S)")

fun LazyListScope.aboutCredits() {
    item {
        Text(
            text = stringResource(R.string.about_credits_header),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
        )
    }
    CREDITS.forEach { credit ->
        item { CreditItem(credit) }
    }
}

@Composable
private fun CreditItem(credit: Credit) {
    var open by rememberSaveable { mutableStateOf(false) }
    org.stypox.dicio.settings.ui.SettingsItem(
        title = stringResource(credit.title),
        icon = credit.icon,
        description = stringResource(credit.summary),
        modifier = Modifier.clickable { open = true },
    )
    if (open) {
        CreditDialog(credit, onDismiss = { open = false })
    }
}

@Composable
private fun CreditDialog(credit: Credit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val licenseText = remember(credit.licenseAsset) {
        credit.licenseAsset?.let { name ->
            context.assets.open("licenses/$name").bufferedReader().use { it.readText() }
                // the files are wrapped at 80 columns: let the dialog wrap paragraphs itself
                .replace(SOFT_LINE_BREAK, " ")
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(credit.title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(credit.details))
                if (licenseText != null) {
                    Text(
                        text = licenseText,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.about_credit_close))
            }
        },
        dismissButton = {
            TextButton(onClick = { ShareUtils.openUrlInBrowser(context, credit.link) }) {
                Text(stringResource(R.string.about_credit_open_link))
            }
        },
    )
}
