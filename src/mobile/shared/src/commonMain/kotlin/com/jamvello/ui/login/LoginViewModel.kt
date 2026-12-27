package com.jamvello.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.data.AuthRepository
import com.jamvello.data.remote.ApiException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class LoginStep { SIGN_IN, CREATE_PROFILE, DONE }

data class LoginUiState(
    val step: LoginStep = LoginStep.SIGN_IN,
    val error: String? = null,
    val isBusy: Boolean = false,
)

private val USERNAME = Regex("[a-z0-9_]{3,30}")
private const val MAX_NAME_LENGTH = 80

class LoginViewModel(private val auth: AuthRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState = _uiState.asStateFlow()

    fun logIn(email: String, password: String) = when {
        email.isBlank() -> showError("Enter your email")
        password.isEmpty() -> showError("Enter your password")
        else -> submit { if (auth.logIn(email, password)) LoginStep.DONE else LoginStep.CREATE_PROFILE }
    }

    fun createProfile(username: String, displayName: String) = when {
        !USERNAME.matches(username) ->
            showError("The username needs 3 to 30 lowercase letters, digits or underscores")
        displayName.isBlank() || displayName.trim().length > MAX_NAME_LENGTH ->
            showError("Enter a name of up to $MAX_NAME_LENGTH characters")
        else -> submit {
            auth.createProfile(username, displayName.trim())
            LoginStep.DONE
        }
    }

    fun startOver() {
        _uiState.value = LoginUiState()
    }

    fun showError(message: String) {
        _uiState.value = _uiState.value.copy(error = message, isBusy = false)
    }

    private fun submit(action: suspend () -> LoginStep) {
        if (_uiState.value.isBusy) return
        _uiState.value = _uiState.value.copy(error = null, isBusy = true)
        viewModelScope.launch {
            try {
                _uiState.value = LoginUiState(action())
            } catch (e: ApiException) {
                showError(if (e.code == "CONFLICT") "This username is already taken" else e.userMessage)
            }
        }
    }
}
