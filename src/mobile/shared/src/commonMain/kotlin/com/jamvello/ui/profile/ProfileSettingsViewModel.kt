package com.jamvello.ui.profile

import androidx.lifecycle.ViewModel
import com.jamvello.data.MusicRepository
import com.jamvello.data.PrivacyLevel
import com.jamvello.data.PrivacyRepository
import com.jamvello.data.PrivacySettings
import com.jamvello.ui.Messages
import com.jamvello.ui.launchReporting
import kotlinx.coroutines.flow.StateFlow

class ProfileSettingsViewModel(
    music: MusicRepository,
    private val privacy: PrivacyRepository,
    private val messages: Messages,
) : ViewModel() {
    val userName: String = music.userName
    val settings: StateFlow<PrivacySettings> = privacy.settings

    fun setDefaultLevel(level: PrivacyLevel) {
        launchReporting(messages) { privacy.setDefaultLevel(level) }
    }
}
