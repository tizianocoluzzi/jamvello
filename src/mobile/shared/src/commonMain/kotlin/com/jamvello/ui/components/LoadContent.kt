package com.jamvello.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.jamvello.data.Load
import com.jamvello.ui.text
import com.jamvello.ui.theme.ChartColors
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.common_cancel
import jamvello.shared.generated.resources.common_loading
import jamvello.shared.generated.resources.common_older_content
import jamvello.shared.generated.resources.common_try_again
import org.jetbrains.compose.resources.stringResource

/** Shows [content] once loaded; until then, that it is loading or why it failed. */
@Composable
fun <T> LoadContent(load: Load<T>, onRetry: () -> Unit, content: @Composable (T) -> Unit) {
    when (load) {
        Load.Loading -> EmptyMessage(stringResource(Res.string.common_loading))
        is Load.Failed -> LoadError(load.failure.text(), onRetry)
        is Load.Ready -> Column {
            load.refreshError?.let { LoadError(stringResource(Res.string.common_older_content, it.text()), onRetry) }
            content(load.value)
        }
    }
}

@Composable
private fun LoadError(message: String, onRetry: () -> Unit) {
    Column(Modifier.padding(horizontal = 24.dp, vertical = 24.dp)) {
        ErrorText(message)
        PillButton(
            text = stringResource(Res.string.common_try_again),
            onClick = onRetry,
            modifier = Modifier.padding(top = 12.dp),
            kind = PillKind.SECONDARY,
        )
    }
}

@Composable
fun ConfirmDialog(text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = ChartColors.Paper,
    text = { Text(text, style = MaterialTheme.typography.bodyLarge, color = ChartColors.Ink) },
    confirmButton = { DialogButton(confirm, onConfirm) },
    dismissButton = { DialogButton(stringResource(Res.string.common_cancel), onDismiss) },
)

@Composable
fun NameDialog(label: String, confirm: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    val name = rememberTextFieldState()
    val submit = { if (name.text.isNotBlank()) onConfirm(name.text.trim().toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ChartColors.Paper,
        text = {
            LabelledField(
                label = label,
                state = name,
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
                onDone = submit,
            )
        },
        confirmButton = { DialogButton(confirm, submit) },
        dismissButton = { DialogButton(stringResource(Res.string.common_cancel), onDismiss) },
    )
}

@Composable
private fun DialogButton(text: String, onClick: () -> Unit) = TextButton(onClick) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = ChartColors.Signal)
}
