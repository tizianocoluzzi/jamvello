package com.jamvello.ui.login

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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.jamvello.ui.components.ChartPage
import com.jamvello.ui.components.ErrorText
import com.jamvello.ui.components.LabelledField
import com.jamvello.ui.components.PillButton
import com.jamvello.ui.theme.ChartColors

/** Shown once, the first time an account signs in. */
@Composable
fun CreateProfileScreen(state: LoginUiState, onCreate: (String, String) -> Unit, onBack: () -> Unit) {
    val username = rememberTextFieldState()
    val displayName = rememberTextFieldState()
    val submit = { onCreate(username.text.toString(), displayName.text.toString()) }
    ChartPage("Create your profile", "This is how friends will see you", onBack) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        ) {
            LabelledField("Username", username)
            LabelledField(
                label = "Name",
                state = displayName,
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Done,
                onDone = submit,
            )
            state.error?.let { ErrorText(it) }
            Text(
                text = "No one can see what you play until you change your privacy in Settings.",
                style = MaterialTheme.typography.bodyLarge,
                color = ChartColors.Slate,
            )
            PillButton(if (state.isBusy) "Creating…" else "Create profile", submit, Modifier.fillMaxWidth())
        }
    }
}
