package com.jamvello.ui.server

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.jamvello.ui.components.ChartPage
import com.jamvello.ui.components.ErrorText
import com.jamvello.ui.components.LabelledField
import com.jamvello.ui.components.PillButton
import com.jamvello.ui.components.PillKind
import com.jamvello.ui.theme.ChartColors

@Composable
fun ServerScreen(
    state: ServerUiState,
    onConnect: (String) -> Unit,
    onUseSampleData: () -> Unit,
    onBack: () -> Unit,
) {
    val address = rememberTextFieldState(state.current?.toString().orEmpty())
    val connect = { onConnect(address.text.toString()) }
    ChartPage("Server", state.current?.toString() ?: "Using sample data", onBack) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        ) {
            LabelledField("Address", address, KeyboardType.Uri, imeAction = ImeAction.Done, onDone = connect)
            state.error?.let { ErrorText(it) }
            PillButton(if (state.isChecking) "Connecting…" else "Connect", connect, Modifier.fillMaxWidth())
            if (state.current != null) {
                PillButton("Use sample data", onUseSampleData, Modifier.fillMaxWidth(), PillKind.SECONDARY)
            }
            Explanation("Changing the server logs you out.")
            Explanation(
                "To use your computer, connect it to the same Wi-Fi as this phone and enter its IP address, " +
                    "for example 192.168.1.20. The port is 8000 unless you add another one.",
            )
            Explanation(
                "On the computer, start the server with --host 0.0.0.0, or the phone can't reach it. " +
                    "Then log in as chrision, tiziano or aldo, with any password.",
            )
        }
    }
}

@Composable
private fun Explanation(text: String) =
    Text(text, style = MaterialTheme.typography.bodyLarge, color = ChartColors.Slate)
