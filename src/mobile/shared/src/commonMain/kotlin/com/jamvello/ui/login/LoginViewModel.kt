package com.jamvello.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.data.AuthRepository
import com.jamvello.data.Failure
import com.jamvello.data.FailureReason
import com.jamvello.data.remote.ApiException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class LoginStep { SIGN_IN, CREATE_PROFILE, DONE }

sealed interface LoginError {
    data object EmailMissing : LoginError
    data object PasswordMissing : LoginError
    data object InvalidUsername : LoginError
    data class InvalidName(val maxLength: Int) : LoginError
    data object UsernameTaken : LoginError
    data object LocalNetworkRefused : LoginError
    data class Failed(val failure: Failure) : LoginError
}

data class LoginUiState(
    val step: LoginStep = LoginStep.SIGN_IN,
    val error: LoginError? = null,
    val isBusy: Boolean = false,
)

private val USERNAME = Regex("[a-z0-9_]{3,30}")
private const val MAX_NAME_LENGTH = 80

class LoginViewModel(private val auth: AuthRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState = _uiState.asStateFlow()

    fun logIn(email: String, password: String) = when {
        email.isBlank() -> showError(LoginError.EmailMissing)
        password.isEmpty() -> showError(LoginError.PasswordMissing)
        else -> submit { if (auth.logIn(email, password)) LoginStep.DONE else LoginStep.CREATE_PROFILE }
    }

    fun createProfile(username: String, displayName: String) = when {
        !USERNAME.matches(username) -> showError(LoginError.InvalidUsername)
        displayName.isBlank() || displayName.trim().length > MAX_NAME_LENGTH ->
            showError(LoginError.InvalidName(MAX_NAME_LENGTH))
        else -> submit {
            auth.createProfile(username, displayName.trim())
            LoginStep.DONE
        }
    }

    fun startOver() {
        _uiState.value = LoginUiState()
    }

    fun showError(error: LoginError) {
        _uiState.value = _uiState.value.copy(error = error, isBusy = false)
    }

    private fun submit(action: suspend () -> LoginStep) {
        if (_uiState.value.isBusy) return
        _uiState.value = _uiState.value.copy(error = null, isBusy = true)
        viewModelScope.launch {
            try {
                _uiState.value = LoginUiState(action())
            } catch (e: ApiException) {
                val isTaken = e.failure.reason == FailureReason.ALREADY_TAKEN
                showError(if (isTaken) LoginError.UsernameTaken else LoginError.Failed(e.failure))
            }
        }
    }
}
