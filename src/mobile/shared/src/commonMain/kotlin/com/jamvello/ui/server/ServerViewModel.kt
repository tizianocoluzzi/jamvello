package com.jamvello.ui.server

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.AppContainer
import com.jamvello.data.remote.ApiException
import com.jamvello.data.remote.CloudApi
import com.jamvello.data.remote.ServerAddress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ServerUiState(val current: ServerAddress?, val isChecking: Boolean = false, val error: String? = null)

class ServerViewModel(private val container: AppContainer) : ViewModel() {
    private val _uiState = MutableStateFlow(ServerUiState(container.session.value.server))
    val uiState = _uiState.asStateFlow()

    fun parse(text: String): ServerAddress? {
        val address = ServerAddress.parse(text)
        if (address == null) showError("Enter an address such as 192.168.1.20:8000")
        return address
    }

    fun onLocalNetworkRefused() = showError("Allow access to nearby devices, or the app can't reach your computer.")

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
                showError("$address: ${e.userMessage}")
            } finally {
                api.close()
            }
        }
    }

    fun useSampleData() = container.useServer(null)

    private fun showError(message: String) {
        _uiState.value = ServerUiState(_uiState.value.current, error = message)
    }
}
