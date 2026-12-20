package org.stypox.dicio.skills.metrolist

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.AlwaysWorstScore
import org.dicio.skill.skill.Score
import org.dicio.skill.skill.SkillInfo
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.standard.StandardRecognizerData
import org.dicio.skill.standard.StandardRecognizerSkill
import org.json.JSONArray
import org.json.JSONObject
import org.stypox.dicio.sentences.Sentences.Metrolist
import org.stypox.dicio.skills.metrolist.MetrolistInfo.metrolistDataStore
import org.stypox.dicio.skills.search.ClickMatcher

/**
 * Fork: plays music in Metrolist by voice through its remote API: songs and artists by name,
 * library playlists (also shuffled), "what's playing", and pause / resume / next / previous when
 * Metrolist is named. Plain "pause" or "next" stay with the media skill, whose media keys reach
 * Metrolist too. If the API doesn't answer, Metrolist is opened (its server only runs while the
 * app is open) and the request is tried again.
 */
class MetrolistSkill(correspondingSkillInfo: SkillInfo, data: StandardRecognizerData<Metrolist>) :
    StandardRecognizerSkill<Metrolist>(correspondingSkillInfo, data) {

    override fun score(ctx: SkillContext, input: String): Pair<Score, Metrolist> {
        val result = super.score(ctx, input)
        // "spiel das Lied ab" / "play the video" belong to the media skill
        val song = (result.second as? Metrolist.Play)?.song
        if (song != null && isOnlyMediaWords(song)) {
            return Pair(AlwaysWorstScore, result.second)
        }
        return result
    }

    override suspend fun generateOutput(ctx: SkillContext, inputData: Metrolist): SkillOutput {
        val prefs = ctx.android.metrolistDataStore.data.first()
        if (prefs.token.isBlank()) {
            return MetrolistOutput.NoToken
        }
        val api = MetrolistApi(prefs.token.trim(), prefs.port)
        if (!ensureRunning(ctx.android, api)) {
            return MetrolistOutput.NotRunning
        }

        return when (inputData) {
            is Metrolist.Play -> playSong(api, inputData.song?.trim().orEmpty())
            is Metrolist.PlayPlaylist -> playPlaylist(api, inputData.playlist, shuffle = false)
            is Metrolist.ShufflePlaylist -> playPlaylist(api, inputData.playlist, shuffle = true)
            is Metrolist.NowPlaying -> nowPlaying(api)
            is Metrolist.Pause -> control(api, "pause")
            is Metrolist.Resume -> control(api, "resume")
            is Metrolist.Next -> control(api, "next")
            is Metrolist.Previous -> control(api, "previous")
        }
    }

    /** @return false if Metrolist can't be reached even after opening it */
    private suspend fun ensureRunning(context: Context, api: MetrolistApi): Boolean {
        if (api.call("now_playing") !is MetrolistApi.Result.NotRunning) {
            return true
        }
        val launch = context.packageManager.getLaunchIntentForPackage(METROLIST_PACKAGE)
            ?: return false
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        repeat(START_POLLS) {
            delay(START_POLL_MILLIS)
            if (api.call("now_playing") !is MetrolistApi.Result.NotRunning) {
                return true
            }
        }
        return false
    }

    private suspend fun playSong(api: MetrolistApi, said: String): SkillOutput {
        // "One More Time von Daft Punk" searches better without the "von"
        val query = BY_WORDS.replace(said, " ").replace(SPACES, " ").trim()
        if (query.isEmpty()) {
            return MetrolistOutput.Failed
        }
        val songs = when (val found = api.call(
            "search_songs", JSONObject().put("query", query).put("limit", SEARCH_LIMIT)
        )) {
            is MetrolistApi.Result.Ok -> found.value as? JSONArray ?: JSONArray()
            else -> return found.toOutput()
        }
        val first = songs.optJSONObject(0) ?: return MetrolistOutput.SongNotFound(said)

        // queue the other results after the best match, so that the music goes on
        val ids = JSONArray()
        for (i in 0 until songs.length()) {
            songs.optJSONObject(i)?.optString("video_id")?.takeIf { it.isNotBlank() }
                ?.let(ids::put)
        }
        return when (val played = api.call("play", JSONObject().put("video_ids", ids))) {
            is MetrolistApi.Result.Ok -> MetrolistOutput.Playing(
                title = first.optString("title"),
                artists = first.optString("artists"),
            )
            else -> played.toOutput()
        }
    }

    private suspend fun playPlaylist(
        api: MetrolistApi,
        said: String?,
        shuffle: Boolean,
    ): SkillOutput {
        val wanted = ClickMatcher.normalize(said.orEmpty())
        if (wanted.isEmpty()) {
            return MetrolistOutput.Failed
        }
        val playlists = when (val listed = api.call("list_playlists")) {
            is MetrolistApi.Result.Ok -> listed.value as? JSONArray ?: JSONArray()
            else -> return listed.toOutput()
        }
        val all = (0 until playlists.length()).mapNotNull { playlists.optJSONObject(it) }
        val best = all.maxByOrNull { similarity(wanted, ClickMatcher.normalize(it.optString("name"))) }
        if (best == null ||
            similarity(wanted, ClickMatcher.normalize(best.optString("name"))) < MIN_SIMILARITY
        ) {
            return MetrolistOutput.PlaylistNotFound(said.orEmpty().trim(), all.map { it.optString("name") })
        }

        val body = JSONObject()
            .put("playlist_id", best.optString("playlist_id"))
            .put("shuffle", shuffle)
        return when (val played = api.call("play", body)) {
            is MetrolistApi.Result.Ok -> MetrolistOutput.PlayingPlaylist(best.optString("name"), shuffle)
            else -> played.toOutput()
        }
    }

    private suspend fun nowPlaying(api: MetrolistApi): SkillOutput =
        when (val state = api.call("now_playing")) {
            is MetrolistApi.Result.Ok -> {
                val json = state.value as? JSONObject ?: JSONObject()
                val song = json.optJSONObject("song")
                if (song == null) {
                    MetrolistOutput.NothingPlaying
                } else {
                    MetrolistOutput.NowPlaying(
                        title = song.optString("title"),
                        artists = song.optString("artists"),
                        isPlaying = json.optBoolean("is_playing"),
                    )
                }
            }
            else -> state.toOutput()
        }

    private suspend fun control(api: MetrolistApi, action: String): SkillOutput =
        when (val result = api.call("playback_control", JSONObject().put("action", action))) {
            is MetrolistApi.Result.Ok -> MetrolistOutput.Done
            else -> result.toOutput()
        }

    private fun MetrolistApi.Result.toOutput(): SkillOutput = when (this) {
        MetrolistApi.Result.NotRunning -> MetrolistOutput.NotRunning
        MetrolistApi.Result.Unauthorized -> MetrolistOutput.BadToken
        is MetrolistApi.Result.Error, is MetrolistApi.Result.Ok -> MetrolistOutput.Failed
    }

    /** 1 for the same name; a name containing all words said, or a close spelling, comes next */
    private fun similarity(said: String, name: String): Float {
        if (said == name) return 1f
        val saidWords = said.split(' ')
        val nameWords = name.split(' ')
        if (nameWords.containsAll(saidWords)) return 0.9f
        if (name.contains(said) || said.contains(name)) return 0.85f
        val maxLength = maxOf(said.length, name.length).coerceAtLeast(1)
        return 1f - levenshtein(said, name).toFloat() / maxLength
    }

    private fun levenshtein(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(current[j - 1] + 1, previous[j] + 1, previous[j - 1] + cost)
            }
            previous = current
        }
        return previous[b.length]
    }

    private fun isOnlyMediaWords(text: String): Boolean {
        val words = ClickMatcher.normalize(text).split(' ').filter { it.isNotEmpty() }
        return words.isEmpty() || words.all { it in MEDIA_WORDS }
    }

    companion object {
        const val METROLIST_PACKAGE = "com.metrolist.music"
        private const val SEARCH_LIMIT = 10
        private const val START_POLLS = 16
        private const val START_POLL_MILLIS = 500L
        private const val MIN_SIMILARITY = 0.7f
        private val BY_WORDS = Regex("\\s(von|by)\\s", RegexOption.IGNORE_CASE)
        private val SPACES = Regex("\\s+")
        // normalized (no umlauts), as in the media skill's sentences
        private val MEDIA_WORDS = setOf(
            "das", "den", "die", "der", "ein", "eine", "the", "a", "ab", "an", "wieder", "weiter",
            "audio", "film", "horbuch", "horspiel", "lied", "musik", "musikstuck", "podcast",
            "song", "stream", "stuck", "track", "video", "music", "movie", "it", "something",
            "etwas", "was", "mal",
        )
    }
}
