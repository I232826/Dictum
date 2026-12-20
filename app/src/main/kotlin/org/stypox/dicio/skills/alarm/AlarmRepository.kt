package org.stypox.dicio.skills.alarm

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/** Fork: one alarm or reminder that this app rings itself. */
data class AlarmEntry(
    val id: Int,
    val epochMillis: Long,
    val label: String?,
    val reminder: Boolean,
    /** the weekdays it repeats on, empty for a one-off */
    val repeat: Set<DayOfWeek> = emptySet(),
    /** the time of day it rings at, which a snooze doesn't change */
    val hour: Int = 0,
    val minute: Int = 0,
)

/**
 * Fork: the alarms that are still to ring (or ringing), kept in `files/alarms.json`. An alarm is
 * removed once it was turned off, deleted, or rang out, so nothing piles up.
 */
object AlarmRepository {
    private val TAG = AlarmRepository::class.simpleName
    private const val FILE_NAME = "alarms.json"

    private val alarms = MutableStateFlow<List<AlarmEntry>>(emptyList())
    private var loaded = false

    /** the id of the alarm ringing right now */
    val ringing = MutableStateFlow<Int?>(null)

    @Synchronized
    fun alarms(context: Context): StateFlow<List<AlarmEntry>> {
        if (!loaded) {
            alarms.value = load(context)
            loaded = true
        }
        return alarms.asStateFlow()
    }

    fun get(context: Context, id: Int): AlarmEntry? = alarms(context).value.firstOrNull { it.id == id }

    /** the alarm that rings next */
    fun next(context: Context): AlarmEntry? = alarms(context).value.minByOrNull { it.epochMillis }

    @Synchronized
    fun add(
        context: Context,
        epochMillis: Long,
        label: String?,
        reminder: Boolean,
        repeat: Set<DayOfWeek>,
    ): AlarmEntry {
        val list = alarms(context).value
        val local = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
        val entry = AlarmEntry(
            (list.maxOfOrNull { it.id } ?: 0) + 1, epochMillis, label, reminder,
            repeat, local.hour, local.minute,
        )
        save(context, list + entry)
        return entry
    }

    @Synchronized
    fun update(context: Context, entry: AlarmEntry) =
        save(context, alarms(context).value.map { if (it.id == entry.id) entry else it })

    @Synchronized
    fun remove(context: Context, id: Int) =
        save(context, alarms(context).value.filter { it.id != id })

    private fun save(context: Context, list: List<AlarmEntry>) {
        alarms.value = list.sortedBy { it.epochMillis }
        val json = JSONArray()
        for (a in list) {
            json.put(JSONObject().apply {
                put("id", a.id)
                put("time", a.epochMillis)
                a.label?.let { put("label", it) }
                put("reminder", a.reminder)
                put("repeat", AlarmRepeat.toMask(a.repeat))
                put("hour", a.hour)
                put("minute", a.minute)
            })
        }
        try {
            File(context.filesDir, FILE_NAME).writeText(json.toString())
        } catch (e: Exception) {
            Log.e(TAG, "Can't save alarms", e)
        }
    }

    private fun load(context: Context): List<AlarmEntry> = try {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) emptyList() else {
            val json = JSONArray(file.readText())
            (0 until json.length()).map { i ->
                val o = json.getJSONObject(i)
                val local = Instant.ofEpochMilli(o.getLong("time")).atZone(ZoneId.systemDefault())
                AlarmEntry(
                    id = o.getInt("id"),
                    epochMillis = o.getLong("time"),
                    label = o.optString("label").takeIf { o.has("label") && it.isNotEmpty() },
                    reminder = o.optBoolean("reminder"),
                    repeat = AlarmRepeat.fromMask(o.optInt("repeat")),
                    hour = o.optInt("hour", local.hour),
                    minute = o.optInt("minute", local.minute),
                )
            }.sortedBy { it.epochMillis }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Can't load alarms", e)
        emptyList()
    }
}
