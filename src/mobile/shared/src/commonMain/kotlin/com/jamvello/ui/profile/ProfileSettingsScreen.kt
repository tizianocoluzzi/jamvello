package com.jamvello.ui.profile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jamvello.data.PrivacyLevel
import com.jamvello.data.ThemeMode
import com.jamvello.ui.components.ChartPage
import com.jamvello.ui.components.PillButton
import com.jamvello.ui.components.PillKind
import com.jamvello.ui.components.TitleAndSubtitle
import com.jamvello.ui.components.ToggleRow
import com.jamvello.ui.theme.ChartColors
import com.jamvello.ui.theme.JamvelloTheme
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.ic_chevron
import jamvello.shared.generated.resources.server_title
import jamvello.shared.generated.resources.settings_log_out
import jamvello.shared.generated.resources.settings_privacy
import jamvello.shared.generated.resources.settings_privacy_everyone
import jamvello.shared.generated.resources.settings_privacy_everyone_explanation
import jamvello.shared.generated.resources.settings_privacy_explanation
import jamvello.shared.generated.resources.settings_privacy_friends
import jamvello.shared.generated.resources.settings_privacy_friends_explanation
import jamvello.shared.generated.resources.settings_privacy_private
import jamvello.shared.generated.resources.settings_privacy_private_explanation
import jamvello.shared.generated.resources.settings_section_account
import jamvello.shared.generated.resources.settings_section_appearance
import jamvello.shared.generated.resources.settings_section_developer
import jamvello.shared.generated.resources.settings_section_developer_explanation
import jamvello.shared.generated.resources.settings_section_privacy
import jamvello.shared.generated.resources.settings_test_sounds
import jamvello.shared.generated.resources.settings_test_sounds_explanation
import jamvello.shared.generated.resources.settings_theme
import jamvello.shared.generated.resources.settings_theme_dark
import jamvello.shared.generated.resources.settings_theme_light
import jamvello.shared.generated.resources.settings_theme_system
import jamvello.shared.generated.resources.settings_theme_system_explanation
import jamvello.shared.generated.resources.settings_title
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The space between two sections, and above and below the page. */
private val SECTION_SPACING = 28.dp

@Composable
fun ProfileSettingsScreen(
    userName: String,
    themeMode: ThemeMode,
    defaultLevel: PrivacyLevel,
    hasDeveloperOptions: Boolean,
    playsTestSounds: Boolean,
    serverName: String,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectLevel: (PrivacyLevel) -> Unit,
    onTestSounds: (Boolean) -> Unit,
    onOpenServer: () -> Unit,
    onLogOut: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ChartPage(stringResource(Res.string.settings_title), userName, onBack, modifier) {
        Column(
            verticalArrangement = Arrangement.spacedBy(SECTION_SPACING),
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(vertical = SECTION_SPACING),
        ) {
            Section(Res.string.settings_section_appearance) {
                GroupLabel(Res.string.settings_theme)
                ThemeOptions(themeMode, onSelectTheme)
            }
            Section(Res.string.settings_section_privacy) {
                GroupLabel(Res.string.settings_privacy, Res.string.settings_privacy_explanation)
                PrivacyOptions(defaultLevel, onSelectLevel)
            }
            if (hasDeveloperOptions) {
                Section(Res.string.settings_section_developer) {
                    Explanation(Res.string.settings_section_developer_explanation)
                    DeveloperOptions(playsTestSounds, serverName, onTestSounds, onOpenServer)
                }
            }
            Section(Res.string.settings_section_account) {
                PillButton(
                    text = stringResource(Res.string.settings_log_out),
                    onClick = onLogOut,
                    modifier = Modifier.fillMaxWidth().padding(start = 24.dp, top = 8.dp, end = 24.dp),
                    kind = PillKind.SECONDARY,
                )
            }
        }
    }
}

@Composable
private fun Section(title: StringResource, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.headlineSmall,
            color = ChartColors.Ink,
            modifier = Modifier.padding(horizontal = 24.dp).semantics { heading() },
        )
        content()
    }
}

/** Names a group of options inside a section. */
@Composable
private fun GroupLabel(label: StringResource, explanation: StringResource? = null) {
    Text(
        text = stringResource(label),
        style = MaterialTheme.typography.titleMedium,
        color = ChartColors.Ink,
        modifier = Modifier.padding(start = 24.dp, top = 8.dp, end = 24.dp),
    )
    explanation?.let { Explanation(it) }
}

@Composable
private fun Explanation(text: StringResource) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.bodyLarge,
        color = ChartColors.Slate,
        modifier = Modifier.padding(horizontal = 24.dp),
    )
}

@Composable
private fun ThemeOptions(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Column(Modifier.selectableGroup()) {
        ThemeMode.entries.forEach { mode ->
            val (title, explanation) = when (mode) {
                ThemeMode.LIGHT -> Res.string.settings_theme_light to null
                ThemeMode.DARK -> Res.string.settings_theme_dark to null
                ThemeMode.SYSTEM -> Res.string.settings_theme_system to Res.string.settings_theme_system_explanation
            }
            OptionRow(title, explanation, isSelected = mode == selected, onSelect = { onSelect(mode) })
        }
    }
}

@Composable
private fun PrivacyOptions(selected: PrivacyLevel, onSelect: (PrivacyLevel) -> Unit) {
    Column(Modifier.selectableGroup()) {
        PrivacyLevel.entries.forEach { level ->
            val (title, explanation) = when (level) {
                PrivacyLevel.EVERYONE ->
                    Res.string.settings_privacy_everyone to Res.string.settings_privacy_everyone_explanation
                PrivacyLevel.FRIENDS ->
                    Res.string.settings_privacy_friends to Res.string.settings_privacy_friends_explanation
                PrivacyLevel.PRIVATE ->
                    Res.string.settings_privacy_private to Res.string.settings_privacy_private_explanation
            }
            OptionRow(title, explanation, isSelected = level == selected, onSelect = { onSelect(level) })
        }
    }
}

@Composable
private fun DeveloperOptions(
    playsTestSounds: Boolean,
    serverName: String,
    onTestSounds: (Boolean) -> Unit,
    onOpenServer: () -> Unit,
) {
    ToggleRow(
        title = stringResource(Res.string.settings_test_sounds),
        subtitle = stringResource(Res.string.settings_test_sounds_explanation),
        isOn = playsTestSounds,
        onToggle = onTestSounds,
        modifier = Modifier.heightIn(min = 78.dp).padding(horizontal = 24.dp),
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
        TitleAndSubtitle(stringResource(Res.string.server_title), serverName, Modifier.weight(1f))
        Icon(painterResource(Res.drawable.ic_chevron), null, Modifier.size(24.dp), tint = ChartColors.Slate)
    }
}

/** One choice of a group where exactly one is selected. */
@Composable
private fun OptionRow(title: StringResource, explanation: StringResource?, isSelected: Boolean, onSelect: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(isSelected, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = if (explanation == null) 56.dp else 78.dp)
            .padding(horizontal = 24.dp),
    ) {
        if (explanation == null) {
            Text(
                text = stringResource(title),
                style = MaterialTheme.typography.titleLarge,
                color = ChartColors.Ink,
                modifier = Modifier.weight(1f),
            )
        } else {
            TitleAndSubtitle(stringResource(title), stringResource(explanation), Modifier.weight(1f))
        }
        val color = if (isSelected) ChartColors.Signal else ChartColors.Slate
        Canvas(Modifier.size(26.dp)) {
            drawCircle(color, radius = 11.dp.toPx(), style = Stroke(2.2.dp.toPx()))
            if (isSelected) drawCircle(color, radius = 6.dp.toPx())
        }
    }
}

@Preview(heightDp = 1200)
@Composable
private fun ProfileSettingsLightPreview() = SettingsPreview(ThemeMode.LIGHT)

@Preview(heightDp = 1200)
@Composable
private fun ProfileSettingsDarkPreview() = SettingsPreview(ThemeMode.DARK)

@Preview(heightDp = 1200)
@Composable
private fun ProfileSettingsProductionPreview() = SettingsPreview(ThemeMode.LIGHT, hasDeveloperOptions = false)

@Composable
private fun SettingsPreview(themeMode: ThemeMode, hasDeveloperOptions: Boolean = true) {
    JamvelloTheme(isDark = themeMode == ThemeMode.DARK) {
        ProfileSettingsScreen(
            userName = "Elena Ricci",
            themeMode = themeMode,
            defaultLevel = PrivacyLevel.EVERYONE,
            hasDeveloperOptions = hasDeveloperOptions,
            playsTestSounds = true,
            serverName = "192.168.1.20:8000",
            onSelectTheme = {},
            onSelectLevel = {},
            onTestSounds = {},
            onOpenServer = {},
            onLogOut = {},
            onBack = {},
        )
    }
}
