package com.jamvello.ui.profile

import androidx.lifecycle.ViewModel
import com.jamvello.data.MusicRepository
import com.jamvello.data.PrivacyLevel
import com.jamvello.data.PrivacyRepository
import com.jamvello.data.PrivacySettings
import kotlinx.coroutines.flow.StateFlow

class ProfileSettingsViewModel(music: MusicRepository, private val privacy: PrivacyRepository) : ViewModel() {
    val userName: String = music.userName
    val settings: StateFlow<PrivacySettings> = privacy.settings

    fun setDefaultLevel(level: PrivacyLevel) = privacy.setDefaultLevel(level)
}
