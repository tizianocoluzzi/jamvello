package com.jamvello.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.data.Failure
import com.jamvello.data.remote.ApiException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed interface Message {
    data class Failed(val failure: Failure) : Message
    data class SongSuggested(val songTitle: String, val neighbourName: String) : Message
}

/** Short messages shown once at the bottom of the screen. */
class Messages {
    private val channel = Channel<Message>(Channel.BUFFERED)
    val flow = channel.receiveAsFlow()

    fun show(message: Message) {
        channel.trySend(message)
    }
}

/** Runs an action the user asked for, and tells them if it fails. */
fun ViewModel.launchReporting(messages: Messages, action: suspend () -> Unit) = viewModelScope.launch {
    try {
        action()
    } catch (e: ApiException) {
        messages.show(Message.Failed(e.failure))
    }
}
