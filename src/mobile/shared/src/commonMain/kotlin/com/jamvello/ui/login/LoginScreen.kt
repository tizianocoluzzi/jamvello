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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.jamvello.ui.components.ChartCanvas
import com.jamvello.ui.components.ChartImage
import com.jamvello.ui.components.PillButton
import com.jamvello.ui.components.SheetShape
import com.jamvello.ui.components.extraTopInset
import com.jamvello.ui.components.place
import com.jamvello.ui.theme.ChartColors
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.chart_you
import jamvello.shared.generated.resources.you_marea
import jamvello.shared.generated.resources.you_notte
import jamvello.shared.generated.resources.you_salt
import org.jetbrains.compose.resources.painterResource

@Composable
fun LoginScreen(state: LoginUiState, onLogIn: (String, String) -> Unit, modifier: Modifier = Modifier) {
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
                    ChartImage(Res.drawable.chart_you, 412.dp, 540.dp, Modifier.offset(y = extraTopInset()))
                    Box(Modifier.offset(y = extraTopInset())) {
                        Image(painterResource(Res.drawable.you_salt), null, Modifier.place(215.5, 145.29, 99.95, 86.04))
                        Image(painterResource(Res.drawable.you_marea), null, Modifier.place(236.54, 294.29, 127.98, 115.5))
                        Image(painterResource(Res.drawable.you_notte), null, Modifier.place(62.0, 241.06, 90.06, 103.81))
                        Column(Modifier.offset(24.dp, 52.dp)) {
                            Text("Jamvello", style = MaterialTheme.typography.displaySmall, color = ChartColors.Ink)
                            Text(
                                text = "Hear the music around you",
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
                LoginField("Email") { fieldModifier, textStyle, cursor, decorator ->
                    BasicTextField(
                        state = email,
                        modifier = fieldModifier,
                        textStyle = textStyle,
                        cursorBrush = cursor,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                        decorator = decorator,
                    )
                }
                LoginField("Password") { fieldModifier, textStyle, cursor, decorator ->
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
                state.error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.titleMedium,
                        color = ChartColors.Signal,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                PillButton("Log in", submit, Modifier.fillMaxWidth())
            }
        }
    }
}

/** A label above a text field in the app's style. */
@Composable
private fun LoginField(
    label: String,
    field: @Composable (Modifier, TextStyle, Brush, TextFieldDecorator) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = ChartColors.Ink)
        field(
            Modifier.fillMaxWidth().semantics { contentDescription = label },
            MaterialTheme.typography.bodyLarge.copy(color = ChartColors.Ink),
            SolidColor(ChartColors.Signal),
            { innerField ->
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .background(ChartColors.OpenWater, RoundedCornerShape(24.dp))
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 18.dp),
                ) { innerField() }
            },
        )
    }
}
