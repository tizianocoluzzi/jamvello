package com.jamvello.ui.login

import com.jamvello.data.AuthRepository
import com.jamvello.data.Failure
import com.jamvello.data.FailureReason
import com.jamvello.data.remote.ApiException
import com.jamvello.ui.ViewModelTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest : ViewModelTest() {
    private class TestAuth : AuthRepository {
        val calls = mutableListOf<String>()
        var hasProfile: suspend () -> Boolean = { true }
        var create: suspend () -> Unit = {}

        override suspend fun logIn(email: String, password: String): Boolean {
            calls += "log in $email"
            return hasProfile()
        }

        override suspend fun createProfile(username: String, displayName: String) {
            calls += "create $username, $displayName"
            create()
        }

        override suspend fun logOut() = Unit
    }

    private val auth = TestAuth()
    private val viewModel = LoginViewModel(auth)
    private val state get() = viewModel.uiState.value

    private fun fail(code: String): Nothing = throw ApiException(code, message = "Because")

    @Test
    fun missingFieldsAreReportedWithoutAskingTheServer() = runTest {
        viewModel.logIn(" ", "secret")
        assertEquals(LoginUiState(error = LoginError.EmailMissing), state)
        viewModel.logIn("elena@example.com", "")
        assertEquals(LoginUiState(error = LoginError.PasswordMissing), state)
        runCurrent()
        assertEquals(emptyList(), auth.calls)
    }

    @Test
    fun loggingInIsBusyOnceAndThenDone() = runTest {
        val reply = CompletableDeferred<Boolean>()
        auth.hasProfile = { reply.await() }
        viewModel.showError(LoginError.LocalNetworkRefused)
        assertEquals(LoginUiState(error = LoginError.LocalNetworkRefused), state)

        repeat(2) { viewModel.logIn("elena@example.com", "secret") }
        runCurrent()
        assertEquals(LoginUiState(isBusy = true), state)
        assertEquals(listOf("log in elena@example.com"), auth.calls)

        reply.complete(true)
        runCurrent()
        assertEquals(LoginUiState(LoginStep.DONE), state)
    }

    @Test
    fun aFailedLoginCanBeTriedAgain() = runTest {
        auth.hasProfile = { fail(ApiException.NETWORK) }
        viewModel.logIn("elena@example.com", "secret")
        runCurrent()
        assertEquals(LoginUiState(error = LoginError.Failed(Failure(FailureReason.NETWORK))), state)

        auth.hasProfile = { true }
        viewModel.logIn("elena@example.com", "secret")
        runCurrent()
        assertEquals(LoginUiState(LoginStep.DONE), state)
    }

    @Test
    fun anAccountWithoutAProfileCreatesOne() = runTest {
        auth.hasProfile = { false }
        viewModel.logIn("elena@example.com", "secret")
        runCurrent()
        assertEquals(LoginUiState(LoginStep.CREATE_PROFILE), state)

        auth.create = { fail("CONFLICT") }
        viewModel.createProfile("elena_r", "Elena")
        runCurrent()
        assertEquals(LoginUiState(LoginStep.CREATE_PROFILE, LoginError.UsernameTaken), state)

        auth.create = { fail("VALIDATION_ERROR") }
        viewModel.createProfile("elena_r", "Elena")
        runCurrent()
        val refused = LoginError.Failed(Failure(FailureReason.INVALID_DETAILS))
        assertEquals(LoginUiState(LoginStep.CREATE_PROFILE, refused), state)

        auth.create = {}
        viewModel.createProfile("elena_r", " Elena Ricci ")
        runCurrent()
        assertEquals(LoginUiState(LoginStep.DONE), state)
        assertEquals("create elena_r, Elena Ricci", auth.calls.last())
    }

    @Test
    fun profileDetailsAreCheckedBeforeSending() = runTest {
        for (username in listOf("", "ab", "Elena", "elena ricci", "e".repeat(31))) {
            viewModel.createProfile(username, "Elena")
            assertEquals(LoginError.InvalidUsername, state.error, username)
        }
        for (name in listOf(" ", "n".repeat(81))) {
            viewModel.createProfile("elena_r", name)
            assertEquals(LoginError.InvalidName(maxLength = 80), state.error, name)
        }
        runCurrent()
        assertEquals(emptyList(), auth.calls)

        val longest = "n".repeat(80)
        viewModel.createProfile("e".repeat(30), " $longest ")
        runCurrent()
        assertEquals(listOf("create ${"e".repeat(30)}, $longest"), auth.calls)
    }
}
