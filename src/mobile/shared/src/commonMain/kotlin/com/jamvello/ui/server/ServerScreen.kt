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
import com.jamvello.ui.text
import com.jamvello.ui.theme.ChartColors
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.server_address
import jamvello.shared.generated.resources.server_connect
import jamvello.shared.generated.resources.server_connecting
import jamvello.shared.generated.resources.server_error_failed
import jamvello.shared.generated.resources.server_error_invalid_address
import jamvello.shared.generated.resources.server_error_local_network
import jamvello.shared.generated.resources.server_note_address
import jamvello.shared.generated.resources.server_note_logs_out
import jamvello.shared.generated.resources.server_note_start
import jamvello.shared.generated.resources.server_title
import jamvello.shared.generated.resources.server_use_sample_data
import jamvello.shared.generated.resources.server_using_sample_data
import org.jetbrains.compose.resources.stringResource

@Composable
fun ServerScreen(
    state: ServerUiState,
    onConnect: (String) -> Unit,
    onUseSampleData: () -> Unit,
    onBack: () -> Unit,
) {
    val address = rememberTextFieldState(state.current?.toString().orEmpty())
    val connect = { onConnect(address.text.toString()) }
    ChartPage(
        title = stringResource(Res.string.server_title),
        subtitle = state.current?.toString() ?: stringResource(Res.string.server_using_sample_data),
        onBack = onBack,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        ) {
            LabelledField(
                label = stringResource(Res.string.server_address),
                state = address,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
                onDone = connect,
            )
            state.error?.let { ErrorText(it.text()) }
            PillButton(
                text = stringResource(
                    if (state.isChecking) Res.string.server_connecting else Res.string.server_connect,
                ),
                onClick = connect,
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.current != null) {
                PillButton(
                    text = stringResource(Res.string.server_use_sample_data),
                    onClick = onUseSampleData,
                    modifier = Modifier.fillMaxWidth(),
                    kind = PillKind.SECONDARY,
                )
            }
            Explanation(stringResource(Res.string.server_note_logs_out))
            Explanation(stringResource(Res.string.server_note_address))
            Explanation(stringResource(Res.string.server_note_start))
        }
    }
}

@Composable
private fun ServerError.text(): String = when (this) {
    ServerError.InvalidAddress -> stringResource(Res.string.server_error_invalid_address)
    ServerError.LocalNetworkRefused -> stringResource(Res.string.server_error_local_network)
    is ServerError.Failed -> stringResource(Res.string.server_error_failed, address.toString(), failure.text())
}

@Composable
private fun Explanation(text: String) =
    Text(text, style = MaterialTheme.typography.bodyLarge, color = ChartColors.Slate)
