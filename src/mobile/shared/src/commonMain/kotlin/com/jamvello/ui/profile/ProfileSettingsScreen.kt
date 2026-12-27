package com.jamvello.ui.profile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jamvello.data.PrivacyLevel
import com.jamvello.ui.components.ChartPage
import com.jamvello.ui.components.PillButton
import com.jamvello.ui.components.PillKind
import com.jamvello.ui.components.TitleAndSubtitle
import com.jamvello.ui.components.ToggleRow
import com.jamvello.ui.theme.ChartColors
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.ic_chevron
import org.jetbrains.compose.resources.painterResource

@Composable
fun ProfileSettingsScreen(
    userName: String,
    defaultLevel: PrivacyLevel,
    serverName: String,
    playsTestSounds: Boolean,
    onTestSounds: (Boolean) -> Unit,
    onSelectLevel: (PrivacyLevel) -> Unit,
    onOpenServer: () -> Unit,
    onLogOut: () -> Unit,
    onBack: () -> Unit,
) {
    ChartPage("Profile settings", userName, onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 20.dp)) {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)) {
                Text(
                    text = "Default privacy",
                    style = MaterialTheme.typography.headlineSmall,
                    color = ChartColors.Ink,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = "Who can see what you play and join your queue.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = ChartColors.Slate,
                )
            }
            Column(Modifier.selectableGroup()) {
                PrivacyLevel.entries.forEach { level ->
                    PrivacyOption(level, isSelected = level == defaultLevel, onSelect = { onSelectLevel(level) })
                }
            }
            ToggleRow(
                title = "Test sounds",
                subtitle = "Play a melody when a song has no audio",
                isOn = playsTestSounds,
                onToggle = onTestSounds,
                modifier = Modifier.padding(top = 12.dp).heightIn(min = 78.dp).padding(horizontal = 24.dp),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenServer)
                    .heightIn(min = 78.dp)
                    .padding(horizontal = 24.dp),
            ) {
                TitleAndSubtitle("Server", serverName, Modifier.weight(1f))
                Image(painterResource(Res.drawable.ic_chevron), null, Modifier.size(24.dp))
            }
            PillButton("Log out", onLogOut, Modifier.fillMaxWidth().padding(24.dp, 12.dp), PillKind.SECONDARY)
        }
    }
}

@Composable
private fun PrivacyOption(level: PrivacyLevel, isSelected: Boolean, onSelect: () -> Unit) {
    val (title, explanation) = when (level) {
        PrivacyLevel.EVERYONE -> "Everyone nearby" to "Neighbours and friends"
        PrivacyLevel.FRIENDS -> "Friends only" to "Neighbours you don't know can't see you"
        PrivacyLevel.PRIVATE -> "Private" to "No one, until you choose to share"
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(isSelected, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 78.dp)
            .padding(horizontal = 24.dp),
    ) {
        TitleAndSubtitle(title, explanation, Modifier.weight(1f))
        Canvas(Modifier.size(26.dp)) {
            val color = if (isSelected) ChartColors.Signal else ChartColors.Slate
            drawCircle(color, radius = 11.dp.toPx(), style = Stroke(2.2.dp.toPx()))
            if (isSelected) drawCircle(color, radius = 6.dp.toPx())
        }
    }
}
