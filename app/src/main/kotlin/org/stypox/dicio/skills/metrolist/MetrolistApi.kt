package org.stypox.dicio.skills.metrolist

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Fork: client for Metrolist's local remote API (`docs/remote-api.md` in the Metrolist repo):
 * `POST http://127.0.0.1:<port>/api/v1/<operation>` with a JSON body and a bearer token. The
 * server only listens on loopback and only while Metrolist is running, so nothing leaves the
 * phone (searching makes Metrolist itself query YouTube Music).
 */
class MetrolistApi(private val token: String, port: Int) {
    private val base = "http://127.0.0.1:${if (port in 1..65535) port else DEFAULT_PORT}/api/v1"

    sealed interface Result {
        /** the response: a JSONObject or a JSONArray, depending on the operation */
        data class Ok(val value: Any) : Result
        /** connection refused: Metrolist is closed or its remote API is off */
        data object NotRunning : Result
        /** 401: the token is wrong or was revoked */
        data object Unauthorized : Result
        data class Error(val message: String) : Result
    }

    suspend fun call(operation: String, body: JSONObject = JSONObject()): Result =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("$base/$operation")
                .header("Authorization", "Bearer $token")
                // OkHttp sends no Origin header, which Metrolist would refuse
                .post(body.toString().toRequestBody(JSON))
                .build()
            try {
                client.newCall(request).execute().use { response ->
                    val text = response.body.string()
                    when {
                        response.code == 401 -> Result.Unauthorized
                        !response.isSuccessful -> Result.Error(
                            runCatching { JSONObject(text).getString("error") }
                                .getOrDefault("HTTP ${response.code}")
                        )
                        text.isBlank() -> Result.Ok(JSONObject())
                        else -> Result.Ok(JSONTokener(text).nextValue())
                    }
                }
            } catch (e: IOException) {
                Result.NotRunning
            } catch (e: JSONException) {
                Result.Error("invalid response")
            }
        }

    companion object {
        const val DEFAULT_PORT = 8765
        private val JSON = "application/json".toMediaType()
        private val client = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            // searching goes to YouTube Music and can take a while
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
