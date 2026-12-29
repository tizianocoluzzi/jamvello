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
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.create_profile_name
import jamvello.shared.generated.resources.create_profile_privacy_note
import jamvello.shared.generated.resources.create_profile_submit
import jamvello.shared.generated.resources.create_profile_submitting
import jamvello.shared.generated.resources.create_profile_subtitle
import jamvello.shared.generated.resources.create_profile_title
import jamvello.shared.generated.resources.create_profile_username
import org.jetbrains.compose.resources.stringResource

/** Shown once, the first time an account signs in. */
@Composable
fun CreateProfileScreen(state: LoginUiState, onCreate: (String, String) -> Unit, onBack: () -> Unit) {
    val username = rememberTextFieldState()
    val displayName = rememberTextFieldState()
    val submit = { onCreate(username.text.toString(), displayName.text.toString()) }
    ChartPage(
        title = stringResource(Res.string.create_profile_title),
        subtitle = stringResource(Res.string.create_profile_subtitle),
        onBack = onBack,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        ) {
            LabelledField(stringResource(Res.string.create_profile_username), username)
            LabelledField(
                label = stringResource(Res.string.create_profile_name),
                state = displayName,
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Done,
                onDone = submit,
            )
            state.error?.let { ErrorText(it.text()) }
            Text(
                text = stringResource(Res.string.create_profile_privacy_note),
                style = MaterialTheme.typography.bodyLarge,
                color = ChartColors.Slate,
            )
            PillButton(
                text = stringResource(
                    if (state.isBusy) Res.string.create_profile_submitting else Res.string.create_profile_submit,
                ),
                onClick = submit,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
