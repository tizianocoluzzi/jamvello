package com.jamvello.data

import com.jamvello.data.remote.ApiException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class RefreshableTest {
    private val offline = Failure(FailureReason.NETWORK)
    private var answer: suspend () -> String = { "first" }
    private val refreshable = Refreshable { answer() }
    private val state get() = refreshable.state.value

    private fun failing(): suspend () -> String = { throw ApiException(ApiException.NETWORK, message = "lost") }

    @Test
    fun aFailedRefreshKeepsTheLastValueUntilOneSucceeds() = runTest {
        assertEquals(Load.Loading, state)
        refreshable.refresh()
        assertEquals(Load.Ready("first"), state)

        answer = failing()
        refreshable.refresh()
        assertEquals(Load.Ready("first", offline), state)
        assertEquals(Load.Ready(5, offline), state.map { it.length })

        answer = { "second" }
        refreshable.refresh()
        assertEquals(Load.Ready("second"), state)
    }

    @Test
    fun tryingAgainAfterAFirstFailureShowsLoading() = runTest {
        answer = failing()
        refreshable.refresh()
        assertEquals(Load.Failed(offline), state)

        val reply = CompletableDeferred<String>()
        answer = { reply.await() }
        launch { refreshable.refresh() }
        runCurrent()
        assertEquals(Load.Loading, state)
        reply.complete("first")
        runCurrent()
        assertEquals(Load.Ready("first"), state)
    }
}
