package org.stypox.dicio

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.datastore.core.DataStore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.stypox.dicio.io.input.stt_popup.SttPopupActivity
import org.stypox.dicio.settings.datastore.UserSettings
import javax.inject.Inject

/**
 * Fork: receives the assist and voice command intents (assist gesture, long press on home,
 * headset button) and forwards them to the popup or to the app, depending on the
 * "Assistant as popup" setting. It has no UI of its own.
 */
@AndroidEntryPoint
class AssistActivity : ComponentActivity() {

    @Inject
    lateinit var dataStore: DataStore<UserSettings>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val target = if (usePopup(dataStore)) SttPopupActivity::class.java else MainActivity::class.java
        startActivity(
            Intent(intent).setClass(this, target)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }

    companion object {
        /** Whether the assist button and the wake word should open the popup. */
        fun usePopup(dataStore: DataStore<UserSettings>): Boolean =
            runBlocking { dataStore.data.first().assistantPopup }
    }
}
