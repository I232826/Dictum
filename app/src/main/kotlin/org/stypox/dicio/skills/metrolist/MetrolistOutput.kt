package org.stypox.dicio.skills.metrolist

import org.dicio.skill.context.SkillContext
import org.stypox.dicio.R
import org.stypox.dicio.io.graphical.HeadlineSpeechSkillOutput
import org.stypox.dicio.util.getString

/** Fork: what the Metrolist skill says (and shows as a headline). */
sealed interface MetrolistOutput : HeadlineSpeechSkillOutput {
    data object NoToken : MetrolistOutput {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_metrolist_no_token)
    }

    data object NotRunning : MetrolistOutput {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_metrolist_not_running)
    }

    data object BadToken : MetrolistOutput {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_metrolist_bad_token)
    }

    data object Failed : MetrolistOutput {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_metrolist_failed)
    }

    data object Done : MetrolistOutput {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_metrolist_done)
    }

    data object NothingPlaying : MetrolistOutput {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_metrolist_nothing_playing)
    }

    data class SongNotFound(val query: String) : MetrolistOutput {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_metrolist_song_not_found, query)
    }

    data class PlaylistNotFound(val query: String, val names: List<String>) : MetrolistOutput {
        override fun getSpeechOutput(ctx: SkillContext) = if (names.isEmpty()) {
            ctx.getString(R.string.skill_metrolist_no_playlists)
        } else {
            ctx.getString(
                R.string.skill_metrolist_playlist_not_found,
                query,
                names.take(MAX_LISTED).joinToString(", "),
            )
        }
    }

    data class Playing(val title: String, val artists: String) : MetrolistOutput {
        override fun getSpeechOutput(ctx: SkillContext) = if (artists.isBlank()) {
            ctx.getString(R.string.skill_metrolist_playing, title)
        } else {
            ctx.getString(R.string.skill_metrolist_playing_by, title, artists)
        }
    }

    data class PlayingPlaylist(val name: String, val shuffled: Boolean) : MetrolistOutput {
        override fun getSpeechOutput(ctx: SkillContext) = ctx.getString(
            if (shuffled) R.string.skill_metrolist_playing_playlist_shuffled
            else R.string.skill_metrolist_playing_playlist,
            name,
        )
    }

    data class NowPlaying(
        val title: String,
        val artists: String,
        val isPlaying: Boolean,
    ) : MetrolistOutput {
        override fun getSpeechOutput(ctx: SkillContext): String {
            val song = if (artists.isBlank()) title
                else ctx.getString(R.string.skill_metrolist_title_by, title, artists)
            return ctx.getString(
                if (isPlaying) R.string.skill_metrolist_now_playing
                else R.string.skill_metrolist_now_paused,
                song,
            )
        }
    }

    companion object {
        private const val MAX_LISTED = 6
    }
}
