// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import it.allard.etincelle.core.model.DrmSpec
import it.allard.etincelle.core.model.PlaybackSource
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TitledPlayerTest {
    // A player whose item is named [item], and those listening to it, in the order they came.
    private var item = "Started on"
    private val listeners = mutableListOf<Player.Listener>()
    private fun inner(type: Class<out Player>) = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
        when (method.name) {
            "getMediaMetadata" -> titled(item)
            "addListener" -> null.also { if (args[0] !in listeners) listeners += args[0] as Player.Listener }
            "removeListener" -> null.also { listeners -= args[0] as Player.Listener }
            else -> null
        }
    } as Player

    private fun titled(title: String) = MediaMetadata.Builder().setTitle(title).build()

    private val told = mutableListOf<String>()
    private val session = object : Player.Listener {
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            told += mediaMetadata.title.toString()
        }
    }
    private val player = TitledPlayer(inner(Player::class.java)).also { it.addListener(session) }

    @Test
    fun theTitleSetIsShownAndTold() {
        assertEquals("Started on", player.mediaMetadata.title)
        player.title = "On now"
        player.title = "On now"
        assertEquals("On now", player.mediaMetadata.title)
        assertEquals(listOf("On now"), told)
    }

    @Test
    fun whatThePlayerSaysOfItsItemDoesNotHideIt() {
        player.title = "On now"
        told.clear()
        listeners.toList().forEach { it.onMediaMetadataChanged(titled(item)) }
        assertEquals("On now", told.last())
    }

    @Test
    fun withoutOneTheItemIsToldOnce() {
        listeners.toList().forEach { it.onMediaMetadataChanged(titled(item)) }
        assertEquals(listOf("Started on"), told)
    }

    @Test
    fun anotherItemHasItsOwnTitle() {
        player.title = "On now"
        item = "Next channel"
        listeners.toList().forEach { it.onMediaItemTransition(null, 0) }
        assertEquals("Next channel", player.mediaMetadata.title)
        assertEquals("Next channel", told.last())
    }

    @Test
    fun theSameChannelLoadedAgainHereKeepsIt() {
        val here = TitledPlayer(inner(ExoPlayer::class.java))
        val channel = PlaybackSource("a", DrmSpec.None, isLive = true, originChannelId = "1")
        here.plays(channel)
        here.title = "Before"
        here.plays(channel.copy(manifestUrl = "b", title = "On now"))
        assertEquals("Before", here.mediaMetadata.title)

        // Another channel, or the same one once this one was closed, is what it says it is.
        here.plays(channel.copy(originChannelId = "2"))
        assertEquals("Started on", here.mediaMetadata.title)
        here.title = "Before"
        here.plays(null)
        here.plays(channel.copy(originChannelId = "2"))
        assertEquals("Started on", here.mediaMetadata.title)
    }

    @Test
    fun theSameChannelAskedForAgainOnACastHasItsOwn() {
        val channel = PlaybackSource("a", DrmSpec.None, isLive = true, originChannelId = "1")
        player.plays(channel)
        player.title = "Before"
        player.plays(channel.copy(fromStart = true))
        assertEquals("Started on", player.mediaMetadata.title)
    }

    @Test
    fun aListenerThatLeftIsNotTold() {
        assertTrue(listeners.size > 1)
        player.removeListener(session)
        player.title = "On now"
        assertTrue(told.isEmpty())
        assertEquals(1, listeners.size)
        assertFalse(player.playsHere)
    }
}
