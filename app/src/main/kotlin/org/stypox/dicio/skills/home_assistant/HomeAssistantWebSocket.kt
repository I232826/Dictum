package org.stypox.dicio.skills.home_assistant

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

/**
 * Fork: reads what Assist may control through Home Assistant's WebSocket API (`/api/websocket`):
 * authenticate with the access token, then `get_states`, the entity / device / area registries,
 * `homeassistant/expose_entity/list` (admin only) and the aliases of the exposed entities.
 */
class HomeAssistantWebSocket(private val base: HttpUrl, private val token: String) {

    sealed interface Result {
        data class Ok(val overview: HomeAssistantRegistry.Overview) : Result
        data object Unreachable : Result
        data object Unauthorized : Result
        data class Error(val message: String) : Result
    }

    private class Failed(val result: Result) : Exception()

    suspend fun loadOverview(): Result = withTimeoutOrNull(TIMEOUT_MILLIS) {
        val messages = Channel<String>(Channel.UNLIMITED)
        val listener = object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                messages.trySend(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                messages.close(t)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                messages.close()
            }
        }
        val request = Request.Builder()
            .url(base.newBuilder().addPathSegments("api/websocket").build())
            .build()
        val socket = client.newWebSocket(request, listener)
        try {
            suspend fun next(): JsonObject {
                val text = try {
                    messages.receive()
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    throw Failed(Result.Unreachable)
                }
                return Json.parseToJsonElement(text) as? JsonObject
                    ?: throw Failed(Result.Error("invalid message"))
            }

            fun type(o: JsonObject) = (o["type"] as? JsonPrimitive)?.contentOrNull

            // 1. authenticate
            if (type(next()) != "auth_required") throw Failed(Result.Error("no auth_required"))
            socket.send(buildJsonObject {
                put("type", "auth")
                put("access_token", token)
            }.toString())
            when (type(next())) {
                "auth_ok" -> {}
                "auth_invalid" -> throw Failed(Result.Unauthorized)
                else -> throw Failed(Result.Error("unexpected auth answer"))
            }

            // 2. the registries and states, all at once; a failed command gives null
            val commands = mapOf(
                1 to "get_states",
                2 to "config/entity_registry/list",
                3 to "config/device_registry/list",
                4 to "config/area_registry/list",
                5 to "homeassistant/expose_entity/list",
            )
            for ((id, command) in commands) {
                socket.send(buildJsonObject {
                    put("id", id)
                    put("type", command)
                }.toString())
            }
            val results = mutableMapOf<Int, kotlinx.serialization.json.JsonElement?>()
            while (results.size < commands.size) {
                val message = next()
                if (type(message) != "result") continue
                val id = message["id"]?.jsonPrimitive?.intOrNull ?: continue
                val success = message["success"]?.jsonPrimitive?.booleanOrNull == true
                results[id] = if (success) message["result"] else null
            }
            val states = results[1] as? JsonArray
                ?: throw Failed(Result.Error("get_states failed"))
            val exposed = (results[5] as? JsonObject)?.get("exposed_entities") as? JsonObject

            // 3. aliases of the exposed entities (what else they can be called)
            var details: JsonObject? = null
            if (exposed != null) {
                val ids = HomeAssistantRegistry.exposedIds(exposed)
                if (ids.isNotEmpty()) {
                    socket.send(buildJsonObject {
                        put("id", 6)
                        put("type", "config/entity_registry/get_entries")
                        put("entity_ids", buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } })
                    }.toString())
                    while (true) {
                        val message = next()
                        if (type(message) == "result" &&
                            message["id"]?.jsonPrimitive?.intOrNull == 6
                        ) {
                            details = message["result"] as? JsonObject
                            break
                        }
                    }
                }
            }

            Result.Ok(
                HomeAssistantRegistry.build(
                    states = states,
                    entityRegistry = results[2] as? JsonArray,
                    deviceRegistry = results[3] as? JsonArray,
                    areaRegistry = results[4] as? JsonArray,
                    exposed = exposed,
                    details = details,
                )
            )
        } catch (e: Failed) {
            e.result
        } catch (e: kotlinx.serialization.SerializationException) {
            Result.Error("invalid message")
        } finally {
            socket.close(1000, null)
        }
    } ?: Result.Unreachable

    companion object {
        private const val TIMEOUT_MILLIS = 15_000L
        private val client = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .build()
    }
}
