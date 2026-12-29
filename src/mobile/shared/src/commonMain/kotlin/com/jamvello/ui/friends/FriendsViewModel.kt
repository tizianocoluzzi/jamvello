package com.jamvello.ui.friends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.data.Friend
import com.jamvello.data.FriendList
import com.jamvello.data.FriendRequest
import com.jamvello.data.Load
import com.jamvello.data.MusicRepository
import com.jamvello.data.PlayerRepository
import com.jamvello.data.Song
import com.jamvello.data.valueOrNull
import com.jamvello.ui.Messages
import com.jamvello.ui.launchReporting
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class FriendsViewModel(private val music: MusicRepository, private val messages: Messages) : ViewModel() {
    val friends: StateFlow<Load<FriendList>> = music.friends
    val hasLocationFeatures = music.hasLocationFeatures

    fun refresh() {
        viewModelScope.launch { music.refreshFriends() }
    }

    fun answer(request: FriendRequest, accept: Boolean) {
        launchReporting(messages) { music.answerRequest(request, accept) }
    }
}

class FriendProfileViewModel(
    private val friendId: String,
    private val music: MusicRepository,
    private val player: PlayerRepository,
    private val messages: Messages,
) : ViewModel() {
    val friends: StateFlow<Load<FriendList>> = music.friends
    val hasLocationFeatures = music.hasLocationFeatures

    fun find(list: FriendList): Friend? = list.friends.find { it.id == friendId }

    fun refresh() {
        viewModelScope.launch { music.refreshFriends() }
    }

    fun listenAlong(song: Song) = player.play(listOf(song))

    fun remove(onRemoved: () -> Unit) {
        val friend = friends.value.valueOrNull?.let(::find) ?: return
        launchReporting(messages) {
            music.removeFriend(friend)
            onRemoved()
        }
    }
}
