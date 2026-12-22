package org.stypox.dicio.skills.home_assistant

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Fork: what Home Assistant's Assist may control, built from the WebSocket API's answers
 * (states, entity / device / area registry, exposed entities, aliases). Pure Kotlin.
 */
object HomeAssistantRegistry {

    data class Device(
        val entityId: String,
        val name: String,
        val area: String?,
        val aliases: List<String>,
        val state: String,
        val unit: String?,
    ) {
        val domain: String get() = entityId.substringBefore('.')
    }

    data class Overview(
        /** sorted by area (devices without area last), then by name */
        val devices: List<Device>,
        /**
         * false if the token may not read the "exposed to Assist" list (not an admin): then
         * [devices] are the typical ones Home Assistant exposes by default
         */
        val exposureKnown: Boolean,
    ) {
        val areas: List<String?> get() = devices.map { it.area }.distinct()
    }

    /** the domains Home Assistant exposes to Assist by default (exposed_entities.py) */
    val DEFAULT_EXPOSED_DOMAINS = setOf(
        "climate", "cover", "fan", "humidifier", "light", "media_player", "scene", "switch",
        "todo", "vacuum", "water_heater",
    )

    private fun JsonObject.str(key: String): String? =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull

    fun build(
        states: JsonArray,
        entityRegistry: JsonArray?,
        deviceRegistry: JsonArray?,
        areaRegistry: JsonArray?,
        exposed: JsonObject?,
        details: JsonObject?,
    ): Overview {
        val areaNames = areaRegistry.orEmpty().mapNotNull { it as? JsonObject }
            .mapNotNull { a -> a.str("area_id")?.let { id -> id to (a.str("name") ?: id) } }
            .toMap()
        val deviceAreas = deviceRegistry.orEmpty().mapNotNull { it as? JsonObject }
            .mapNotNull { d -> d.str("id")?.let { id -> id to d.str("area_id") } }
            .toMap()
        val entities = entityRegistry.orEmpty().mapNotNull { it as? JsonObject }
            .mapNotNull { e -> e.str("entity_id")?.let { it to e } }
            .toMap()

        fun isExposed(entityId: String): Boolean = if (exposed != null) {
            (exposed[entityId] as? JsonObject)?.get("conversation")
                ?.jsonPrimitive?.booleanOrNull == true
        } else {
            entityId.substringBefore('.') in DEFAULT_EXPOSED_DOMAINS &&
                entities[entityId]?.str("hidden_by") == null &&
                entities[entityId]?.str("entity_category") == null
        }

        val devices = states.mapNotNull { it as? JsonObject }.mapNotNull { s ->
            val id = s.str("entity_id") ?: return@mapNotNull null
            if (!isExposed(id)) return@mapNotNull null
            val attributes = s["attributes"] as? JsonObject
            val entry = entities[id]
            val areaId = entry?.str("area_id")
                ?: entry?.str("device_id")?.let { deviceAreas[it] }
            val aliases = ((details?.get(id) as? JsonObject)?.get("aliases") as? JsonArray)
                .orEmpty()
                .mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull }
                .filter { it.isNotBlank() }
            Device(
                entityId = id,
                name = attributes?.str("friendly_name")?.takeIf { it.isNotBlank() } ?: id,
                area = areaId?.let { areaNames[it] ?: it },
                aliases = aliases,
                state = s.str("state").orEmpty(),
                unit = attributes?.str("unit_of_measurement"),
            )
        }.sortedWith(
            compareBy<Device>({ it.area == null }, { it.area?.lowercase() }, { it.name.lowercase() })
        )
        return Overview(devices, exposureKnown = exposed != null)
    }

    /** the entity ids in an "exposed_entities" result, for asking their aliases */
    fun exposedIds(exposed: JsonObject): List<String> = exposed.entries
        .filter { (_, v) -> (v as? JsonObject)?.get("conversation")?.jsonPrimitive?.booleanOrNull == true }
        .map { it.key }
}
