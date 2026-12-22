package org.stypox.dicio.skills.home_assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Fork: client for Home Assistant's conversation API (Assist):
 * `POST <url>/api/conversation/process` with `{"text", "language"}` and a long-lived access token.
 * Home Assistant itself understands the sentence (its own intents, areas and aliases, also for
 * Matter devices it controls) and answers with the text to speak.
 */
class HomeAssistantApi(private val base: HttpUrl, private val token: String) {

    sealed interface Result {
        /** what Home Assistant says; [understood] is false for "no_intent_match" and errors */
        data class Reply(val speech: String, val understood: Boolean) : Result
        /** no connection: wrong address, Home Assistant off, or not in the home network */
        data object Unreachable : Result
        /** 401: the token is wrong or was deleted */
        data object Unauthorized : Result
        data class Error(val message: String) : Result
    }

    suspend fun process(text: String, language: String): Result = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("text", text)
            .put("language", language)
            .toString()
        val request = Request.Builder()
            .url(base.newBuilder().addPathSegments("api/conversation/process").build())
            .header("Authorization", "Bearer $token")
            .post(body.toRequestBody(JSON))
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val text = response.body.string()
                when {
                    response.code == 401 || response.code == 403 -> Result.Unauthorized
                    !response.isSuccessful -> Result.Error("HTTP ${response.code}")
                    else -> parse(text)
                }
            }
        } catch (e: IOException) {
            Result.Unreachable
        }
    }

    companion object {
        private val JSON = "application/json".toMediaType()
        private val client = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()

        /**
         * The address typed in the settings as a URL: "192.168.1.10:8123" and
         * "homeassistant.local:8123" become http://...; a trailing "/" or "/api" is dropped.
         */
        fun parseUrl(typed: String): HttpUrl? {
            var s = typed.trim()
            if (s.isEmpty()) return null
            if (!Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(s)) s = "http://$s"
            s = s.removeSuffix("/api").trimEnd('/')
            val url = s.toHttpUrlOrNull() ?: return null
            return url.takeIf { it.host.isNotEmpty() }
        }

        /** Reads the response of /api/conversation/process. */
        fun parse(json: String): Result = try {
            val response = JSONObject(json).getJSONObject("response")
            val speech = response.optJSONObject("speech")
                ?.optJSONObject("plain")
                ?.optString("speech")
                .orEmpty()
                .trim()
            val type = response.optString("response_type")
            Result.Reply(speech, understood = type != "error")
        } catch (e: JSONException) {
            Result.Error("invalid response")
        }
    }
}
