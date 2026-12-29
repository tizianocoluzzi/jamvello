package com.jamvello.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.jamvello.ui.components.ChartCanvas
import com.jamvello.ui.components.ChartImage
import com.jamvello.ui.components.ErrorText
import com.jamvello.ui.components.FieldFrame
import com.jamvello.ui.components.LabelledField
import com.jamvello.ui.components.PillButton
import com.jamvello.ui.components.PillKind
import com.jamvello.ui.components.SheetShape
import com.jamvello.ui.components.extraTopInset
import com.jamvello.ui.components.place
import com.jamvello.ui.text
import com.jamvello.ui.theme.ChartColors
import com.jamvello.ui.theme.ChartDrawables
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.app_name
import jamvello.shared.generated.resources.login_email
import jamvello.shared.generated.resources.login_error_email_missing
import jamvello.shared.generated.resources.login_error_invalid_name
import jamvello.shared.generated.resources.login_error_invalid_username
import jamvello.shared.generated.resources.login_error_local_network
import jamvello.shared.generated.resources.login_error_password_missing
import jamvello.shared.generated.resources.login_error_username_taken
import jamvello.shared.generated.resources.login_password
import jamvello.shared.generated.resources.login_server
import jamvello.shared.generated.resources.login_submit
import jamvello.shared.generated.resources.login_submitting
import jamvello.shared.generated.resources.login_tagline
import jamvello.shared.generated.resources.you_marea
import jamvello.shared.generated.resources.you_notte
import jamvello.shared.generated.resources.you_salt
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun LoginScreen(
    state: LoginUiState,
    serverName: String,
    hasDeveloperOptions: Boolean,
    onLogIn: (String, String) -> Unit,
    onOpenServer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val email = rememberTextFieldState()
    // Not saveable, so the password is never written to the saved instance state.
    val password = remember { TextFieldState() }
    val submit = { onLogIn(email.text.toString(), password.text.toString()) }

    BoxWithConstraints(modifier.fillMaxSize().background(ChartColors.OpenWater).imePadding()) {
        val viewportHeight = maxHeight
        val chartHeight = (490.dp + extraTopInset()) * (maxWidth / 412.dp)
        Column(Modifier.verticalScroll(rememberScrollState())) {
            ChartCanvas {
                Box(Modifier.size(412.dp, 490.dp + extraTopInset())) {
                    ChartImage(ChartDrawables.ChartYou, 412.dp, 540.dp, Modifier.offset(y = extraTopInset()))
                    Box(Modifier.offset(y = extraTopInset())) {
                        Image(painterResource(Res.drawable.you_salt), null, Modifier.place(215.5, 145.29, 99.95, 86.04))
                        Image(painterResource(Res.drawable.you_marea), null, Modifier.place(236.54, 294.29, 127.98, 115.5))
                        Image(painterResource(Res.drawable.you_notte), null, Modifier.place(62.0, 241.06, 90.06, 103.81))
                        Column(Modifier.offset(24.dp, 52.dp)) {
                            Text(
                                text = stringResource(Res.string.app_name),
                                style = MaterialTheme.typography.displaySmall,
                                color = ChartColors.Ink,
                            )
                            Text(
                                text = stringResource(Res.string.login_tagline),
                                style = MaterialTheme.typography.bodyLarge,
                                color = ChartColors.Ink,
                                modifier = Modifier.offset(y = 1.dp),
                            )
                        }
                    }
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = viewportHeight - chartHeight)
                    .clip(SheetShape)
                    .background(ChartColors.Paper)
                    .navigationBarsPadding()
                    .padding(24.dp),
            ) {
                LabelledField(stringResource(Res.string.login_email), email, KeyboardType.Email)
                FieldFrame(stringResource(Res.string.login_password)) { fieldModifier, textStyle, cursor, decorator ->
                    BasicSecureTextField(
                        state = password,
                        modifier = fieldModifier,
                        textStyle = textStyle,
                        cursorBrush = cursor,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        onKeyboardAction = { submit() },
                        decorator = decorator,
                    )
                }
                state.error?.let { ErrorText(it.text()) }
                PillButton(
                    text = stringResource(if (state.isBusy) Res.string.login_submitting else Res.string.login_submit),
                    onClick = submit,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (hasDeveloperOptions) {
                    PillButton(
                        text = stringResource(Res.string.login_server, serverName),
                        onClick = onOpenServer,
                        modifier = Modifier.fillMaxWidth(),
                        kind = PillKind.SECONDARY,
                    )
                }
            }
        }
    }
}

@Composable
internal fun LoginError.text(): String = when (this) {
    LoginError.EmailMissing -> stringResource(Res.string.login_error_email_missing)
    LoginError.PasswordMissing -> stringResource(Res.string.login_error_password_missing)
    LoginError.InvalidUsername -> stringResource(Res.string.login_error_invalid_username)
    is LoginError.InvalidName -> pluralStringResource(Res.plurals.login_error_invalid_name, maxLength, maxLength)
    LoginError.UsernameTaken -> stringResource(Res.string.login_error_username_taken)
    LoginError.LocalNetworkRefused -> stringResource(Res.string.login_error_local_network)
    is LoginError.Failed -> failure.text()
}
