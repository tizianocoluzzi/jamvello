package com.jamvello.ui

import androidx.lifecycle.ViewModel
import com.jamvello.data.Failure
import com.jamvello.data.FailureReason
import com.jamvello.data.remote.ApiException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class MessagesTest : ViewModelTest() {
    private val messages = Messages()
    private val viewModel = object : ViewModel() {}

    private fun TestScope.shown(): List<Message> {
        val shown = mutableListOf<Message>()
        backgroundScope.launch { messages.flow.collect(shown::add) }
        runCurrent()
        return shown
    }

    @Test
    fun aFailedActionIsReported() = runTest {
        viewModel.launchReporting(messages) { throw ApiException("PLAYLIST_FULL", 409, "Full") }
        assertEquals(listOf<Message>(Message.Failed(Failure(FailureReason.PLAYLIST_FULL))), shown())
    }

    @Test
    fun aSuccessfulActionShowsNothing() = runTest {
        var isDone = false
        viewModel.launchReporting(messages) { isDone = true }
        assertEquals(emptyList(), shown())
        assertEquals(true, isDone)
    }

    @Test
    fun messagesWaitForTheScreenAndKeepTheirOrder() = runTest {
        val expected = listOf(Message.SongSuggested("Tetti", "Giulia"), Message.Failed(Failure(FailureReason.NETWORK)))
        expected.forEach(messages::show)
        assertEquals(expected, shown())
    }
}
