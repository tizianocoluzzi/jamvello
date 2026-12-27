package com.jamvello.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.data.remote.ApiException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** Short texts shown once at the bottom of the screen. */
class Messages {
    private val channel = Channel<String>(Channel.BUFFERED)
    val flow = channel.receiveAsFlow()

    fun show(text: String) {
        channel.trySend(text)
    }
}

/** Runs an action the user asked for, and tells them if it fails. */
fun ViewModel.launchReporting(messages: Messages, action: suspend () -> Unit) = viewModelScope.launch {
    try {
        action()
    } catch (e: ApiException) {
        messages.show(e.userMessage)
    }
}
