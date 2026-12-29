package com.jamvello.ui.server

import com.jamvello.AppContainer
import com.jamvello.data.remote.ServerAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Connecting needs a real server, so it is not covered here. */
class ServerViewModelTest {
    private val address = ServerAddress("http", "192.168.1.20", 8000)

    @Test
    fun onlyAnAddressIsAccepted() {
        val viewModel = ServerViewModel(AppContainer(hasDeveloperOptions = true))
        assertEquals(address, viewModel.parse("192.168.1.20"))
        assertEquals(ServerUiState(current = null), viewModel.uiState.value)

        assertNull(viewModel.parse("not an address"))
        assertEquals(ServerUiState(current = null, error = ServerError.InvalidAddress), viewModel.uiState.value)
    }

    @Test
    fun refusingTheLocalNetworkKeepsTheCurrentServer() {
        val container = AppContainer(hasDeveloperOptions = true).apply { useServer(address) }
        val viewModel = ServerViewModel(container)
        viewModel.onLocalNetworkRefused()
        assertEquals(ServerUiState(address, error = ServerError.LocalNetworkRefused), viewModel.uiState.value)

        viewModel.useSampleData()
        assertNull(container.session.value.server)
    }
}
