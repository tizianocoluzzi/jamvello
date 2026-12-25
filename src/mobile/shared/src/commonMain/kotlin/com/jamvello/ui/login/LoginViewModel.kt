package com.jamvello.ui.login

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LoginUiState(val error: String? = null, val isLoggedIn: Boolean = false)

/** Accepts any filled-in form until real authentication exists. Nothing is sent or stored. */
class LoginViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState = _uiState.asStateFlow()

    fun logIn(email: String, password: String) {
        _uiState.value = when {
            email.isBlank() -> LoginUiState(error = "Enter your email")
            password.isEmpty() -> LoginUiState(error = "Enter your password")
            else -> LoginUiState(isLoggedIn = true)
        }
    }
}
