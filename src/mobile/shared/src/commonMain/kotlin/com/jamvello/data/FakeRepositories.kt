package com.jamvello.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update

/** Sample content from the mockup, used until the backend exists. */
object SampleData {
    val mareaBassa = Song("marea-bassa", "Marea bassa", "Nilo Farina", 226)
    val tetti = Song("tetti", "Tetti", "Ada Conti", 198)
    val glasshouse = Song("glasshouse", "Glasshouse", "Paper Ferns", 241)
    val slowTram = Song("slow-tram", "Slow tram", "Linea 19", 312)
    val nottePiena = Song("notte-piena", "Notte piena", "Mara Vento", 205)
    val salt = Song("salt", "Salt", "Low Tide Club", 187)
    val songs = listOf(mareaBassa, tetti, glasshouse, slowTram, nottePiena, salt)

    val neighbours = listOf(
        Neighbour("davide", "Davide", 54, tetti, startedMinutesAgo = 3),
        Neighbour("giulia", "Giulia", 41, mareaBassa, startedMinutesAgo = 1),
        Neighbour("amina", "Amina", 29, glasshouse, startedMinutesAgo = 2),
        Neighbour("sara", "Sara", 34, slowTram, startedMinutesAgo = 4),
        Neighbour("teo", "Teo", 30, slowTram, startedMinutesAgo = 4),
        Neighbour("luca", "Luca", 34, nottePiena, startedMinutesAgo = 2),
    )

    val districts = listOf(
        District("San Lorenzo", "You are here", "Loud with indie and afrobeat.", 6, glasshouse),
        District("Pigneto", "1.5 km south-east", "Dub and trip hop until late.", 23, slowTram),
        District("Testaccio", "3.5 km south-west", "Mostly Roman songwriters.", 41, tetti),
        District("Ostia", "25 km south-west", "Slow summer records.", 12, mareaBassa),
    )

    val playlists = listOf(
        Playlist("low-tide", "Low tide", listOf(mareaBassa, salt, nottePiena), isSharedWithFriends = true),
        Playlist("last-tram", "Last tram home", listOf(slowTram, nottePiena, tetti, glasshouse), isSharedWithFriends = true),
        Playlist("rooftops", "Rooftops", listOf(tetti, mareaBassa)),
        Playlist("greenhouse", "Greenhouse", listOf(glasshouse, salt, slowTram)),
        Playlist("night-study", "Night study", listOf(nottePiena, glasshouse, salt, mareaBassa)),
        Playlist("salt-water", "Salt water", listOf(salt, mareaBassa)),
        Playlist("sunday", "Slow Sunday", listOf(mareaBassa, slowTram, tetti)),
        Playlist("walking", "Walking to Sapienza", emptyList()),
    )

    val friends = listOf(
        Friend(
            "amina", "Amina", glasshouse, 29,
            sharedPlaylists = listOf(Playlist("amina-plants", "Music for plants", listOf(glasshouse, salt))),
        ),
        Friend(
            "sara", "Sara", slowTram, 34,
            sharedPlaylists = listOf(
                Playlist("sara-line-19", "Line 19", listOf(slowTram, tetti, nottePiena)),
                Playlist("sara-after-class", "After class", listOf(mareaBassa, glasshouse)),
            ),
        ),
        Friend("giulia", "Giulia", mareaBassa, 41),
        Friend(
            "bianca", "Bianca", salt,
            sharedPlaylists = listOf(Playlist("bianca-dots", "Dots", listOf(salt, slowTram, mareaBassa))),
        ),
        Friend("carlo", "Carlo", nottePiena),
        Friend("dario", "Dario", tetti),
        Friend("emma", "Emma", hidesMusic = true),
        Friend("fabio", "Fabio"),
        Friend("irene", "Irene"),
        Friend("marta", "Marta", hidesMusic = true),
        Friend("nico", "Nico"),
        Friend("paola", "Paola"),
        Friend("rocco", "Rocco"),
        Friend("viola", "Viola"),
    )
}

class FakeMusicRepository : MusicRepository {
    override val userName = "Elena Ricci"
    override val districtName = "San Lorenzo"
    override val neighbours = flowOf(SampleData.neighbours)
    override val districts = flowOf(SampleData.districts)
    override val playlists = flowOf(SampleData.playlists)
    override val friends = flowOf(SampleData.friends)
    override val songs = SampleData.songs
}

/** Holds the player's state only: no audio is played, so the position does not advance. */
class FakePlayerRepository : PlayerRepository {
    private val _state = MutableStateFlow(
        PlayerState(
            queue = listOf(
                QueuedSong(SampleData.mareaBassa),
                QueuedSong(SampleData.tetti, addedBy = "Teo"),
                QueuedSong(SampleData.salt, addedBy = "Sara"),
                QueuedSong(SampleData.glasshouse),
            ),
            positionSeconds = 94,
            listeners = listOf("Sara", "Teo"),
        ),
    )
    override val state = _state.asStateFlow()

    override fun play(songs: List<Song>, startIndex: Int) {
        val isAlreadyCurrent = songs.getOrNull(startIndex) == state.value.current && songs.size == 1
        if (isAlreadyCurrent) {
            _state.update { it.copy(isPlaying = true) }
        } else if (startIndex in songs.indices) {
            _state.update {
                it.copy(queue = songs.map(::QueuedSong), index = startIndex, positionSeconds = 0, isPlaying = true)
            }
        }
    }

    override fun playFromQueue(index: Int) = _state.update {
        if (index in it.queue.indices && index != it.index) {
            it.copy(index = index, positionSeconds = 0, isPlaying = true)
        } else {
            it
        }
    }

    override fun togglePlaying() = _state.update { it.copy(isPlaying = !it.isPlaying) }

    override fun next() = playFromQueue(state.value.index + 1)

    /** Restarts the song, or goes to the previous one when already at the start. */
    override fun previous() {
        if (state.value.positionSeconds > 0) {
            _state.update { it.copy(positionSeconds = 0) }
        } else {
            playFromQueue(state.value.index - 1)
        }
    }

    override fun seekTo(positionSeconds: Int) = _state.update {
        it.copy(positionSeconds = positionSeconds.coerceIn(0, it.current.durationSeconds))
    }

    override fun toggleSaved() = _state.update {
        val id = it.current.id
        it.copy(savedSongIds = if (id in it.savedSongIds) it.savedSongIds - id else it.savedSongIds + id)
    }

    override fun setNeighboursCanAdd(allowed: Boolean) = _state.update { it.copy(neighboursCanAdd = allowed) }
}

class FakePrivacyRepository : PrivacyRepository {
    private val _settings = MutableStateFlow(PrivacySettings())
    override val settings = _settings.asStateFlow()

    override fun setDefaultLevel(level: PrivacyLevel) =
        _settings.update { it.copy(defaultLevel = level, currentLevel = level) }

    /** Starting to share uses the default level, or friends only when the default is private. */
    override fun setSharing(isSharing: Boolean) = _settings.update {
        val level = when {
            !isSharing -> PrivacyLevel.PRIVATE
            it.defaultLevel == PrivacyLevel.PRIVATE -> PrivacyLevel.FRIENDS
            else -> it.defaultLevel
        }
        it.copy(currentLevel = level)
    }

    override fun setHidesNearHome(hides: Boolean) = _settings.update { it.copy(hidesNearHome = hides) }
}
