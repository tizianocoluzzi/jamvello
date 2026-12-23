package com.jamvello.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FakeRepositoriesTest {

    @Test
    fun sharingAgainUsesTheDefaultLevel() {
        val privacy = FakePrivacyRepository()
        privacy.setDefaultLevel(PrivacyLevel.FRIENDS)
        privacy.setSharing(false)
        assertEquals(PrivacyLevel.PRIVATE, privacy.settings.value.currentLevel)
        privacy.setSharing(true)
        assertEquals(PrivacyLevel.FRIENDS, privacy.settings.value.currentLevel)
    }

    @Test
    fun sharingWithAPrivateDefaultNeverReachesStrangers() {
        val privacy = FakePrivacyRepository()
        privacy.setDefaultLevel(PrivacyLevel.PRIVATE)
        privacy.setSharing(true)
        assertEquals(PrivacyLevel.FRIENDS, privacy.settings.value.currentLevel)
    }

    @Test
    fun nextStopsAtTheEndOfTheQueue() {
        val player = FakePlayerRepository()
        repeat(10) { player.next() }
        assertEquals(player.state.value.queue.lastIndex, player.state.value.index)
    }

    @Test
    fun previousRestartsTheSongBeforeGoingBack() {
        val player = FakePlayerRepository()
        player.next()
        player.previous()
        assertEquals(0, player.state.value.index)

        val restarted = FakePlayerRepository()
        restarted.previous()
        assertEquals(0, restarted.state.value.positionSeconds)
    }

    @Test
    fun seekingStaysWithinTheSong() {
        val player = FakePlayerRepository()
        player.seekTo(120)
        assertEquals(120, player.state.value.positionSeconds)
        player.seekTo(9_999)
        assertEquals(SampleData.mareaBassa.durationSeconds, player.state.value.positionSeconds)
        player.seekTo(-5)
        assertEquals(0, player.state.value.positionSeconds)
    }

    @Test
    fun listeningAlongToTheCurrentSongKeepsTheQueue() {
        val player = FakePlayerRepository()
        player.play(listOf(SampleData.mareaBassa))
        assertTrue(player.state.value.queue.size > 1)
        assertEquals(94, player.state.value.positionSeconds)
    }
}
