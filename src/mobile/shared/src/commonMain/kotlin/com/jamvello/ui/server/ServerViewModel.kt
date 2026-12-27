package com.jamvello.ui.server

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.AppContainer
import com.jamvello.data.Failure
import com.jamvello.data.remote.ApiException
import com.jamvello.data.remote.CloudApi
import com.jamvello.data.remote.ServerAddress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ServerError {
    data object InvalidAddress : ServerError
    data object LocalNetworkRefused : ServerError
    data class Failed(val address: ServerAddress, val failure: Failure) : ServerError
}

data class ServerUiState(
    val current: ServerAddress?,
    val isChecking: Boolean = false,
    val error: ServerError? = null,
)

class ServerViewModel(private val container: AppContainer) : ViewModel() {
    private val _uiState = MutableStateFlow(ServerUiState(container.session.value.server))
    val uiState = _uiState.asStateFlow()

    fun parse(text: String): ServerAddress? {
        val address = ServerAddress.parse(text)
        if (address == null) showError(ServerError.InvalidAddress)
        return address
    }

    fun onLocalNetworkRefused() = showError(ServerError.LocalNetworkRefused)

    /** Switches only after the server has answered, so a typing mistake keeps the current one. */
    fun connect(address: ServerAddress) {
        if (_uiState.value.isChecking) return
        _uiState.value = ServerUiState(_uiState.value.current, isChecking = true)
        viewModelScope.launch {
            val api = CloudApi(address)
            try {
                api.health()
                container.useServer(address)
            } catch (e: ApiException) {
                showError(ServerError.Failed(address, e.failure))
            } finally {
                api.close()
            }
        }
    }

    fun useSampleData() = container.useServer(null)

    private fun showError(error: ServerError) {
        _uiState.value = ServerUiState(_uiState.value.current, error = error)
    }
}
