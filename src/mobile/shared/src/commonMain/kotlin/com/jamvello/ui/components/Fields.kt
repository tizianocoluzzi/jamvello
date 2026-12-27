package com.jamvello.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.jamvello.ui.theme.ChartColors

/** A label above a text field in the app's style. */
@Composable
fun FieldFrame(label: String, field: @Composable (Modifier, TextStyle, Brush, TextFieldDecorator) -> Unit) {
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

@Composable
fun LabelledField(
    label: String,
    state: TextFieldState,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    imeAction: ImeAction = ImeAction.Next,
    onDone: (() -> Unit)? = null,
) = FieldFrame(label) { modifier, textStyle, cursor, decorator ->
    BasicTextField(
        state = state,
        modifier = modifier,
        textStyle = textStyle,
        cursorBrush = cursor,
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(capitalization, autoCorrectEnabled = false, keyboardType, imeAction),
        onKeyboardAction = onDone?.let { done -> { done() } },
        decorator = decorator,
    )
}

@Composable
fun ErrorText(text: String, modifier: Modifier = Modifier) = Text(
    text = text,
    style = MaterialTheme.typography.titleMedium,
    color = ChartColors.Signal,
    modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
)
