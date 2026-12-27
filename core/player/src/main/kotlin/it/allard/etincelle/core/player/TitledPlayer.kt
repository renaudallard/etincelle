// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import it.allard.etincelle.core.model.PlaybackSource
import it.allard.etincelle.core.model.isSameProgramme

/**
 * [player] as a media session shows it: under [title] where one is set, as a live channel keeps the title of
 * the programme it was started on. Only what shows the title is told: media3 can change it in the item that
 * plays, but gives that out as a new playlist, which is a new stream for what else listens to the player
 * (see AdSkipper). Main thread only.
 */
@UnstableApi
class TitledPlayer(private val player: Player) : ForwardingPlayer(player) {

    // Each listener is followed by one telling it the title shown, once it was told that of the item.
    private val titled = mutableMapOf<Player.Listener, Player.Listener>()

    private var played: PlaybackSource? = null

    /** The title shown instead of the item's own; null for that one, as once something else plays. */
    var title: String? = null
        set(value) {
            if (field == value) return
            field = value
            titled.keys.toList().forEach { it.onMediaMetadataChanged(mediaMetadata) }
        }

    /** Whether this device plays, and not one it casts to. */
    val playsHere: Boolean get() = player is ExoPlayer

    init {
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) =
                plays(mediaItem?.localConfiguration?.tag as? PlaybackSource)
        })
    }

    // The same channel loaded again here, after an error say, is still at the programme it was at. On a cast
    // it can be asked for anew, from the start of the one on air, and comes with the title it is to have.
    internal fun plays(source: PlaybackSource?) {
        if (!playsHere || source == null || played?.isSameProgramme(source) != true) title = null
        played = source
    }

    override fun getMediaMetadata(): MediaMetadata {
        val own = super.getMediaMetadata()
        return title?.let { own.buildUpon().setTitle(it).build() } ?: own
    }

    override fun addListener(listener: Player.Listener) {
        super.addListener(listener)
        val after = titled.getOrPut(listener) {
            object : Player.Listener {
                override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                    if (title != null) listener.onMediaMetadataChanged(getMediaMetadata())
                }
            }
        }
        player.addListener(after)
    }

    override fun removeListener(listener: Player.Listener) {
        super.removeListener(listener)
        titled.remove(listener)?.let(player::removeListener)
    }
}
