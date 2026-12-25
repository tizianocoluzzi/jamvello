package com.jamvello

import com.jamvello.data.FakeMusicRepository
import com.jamvello.data.FakePlayerRepository
import com.jamvello.data.FakePrivacyRepository
import com.jamvello.data.MusicRepository
import com.jamvello.data.PlayerRepository
import com.jamvello.data.PrivacyRepository
import com.jamvello.sensors.SensorSampler

/** The app's dependencies. [sensorSampler] is null where sensors are not implemented (iOS). */
class AppContainer(
    val sensorSampler: SensorSampler? = null,
    val music: MusicRepository = FakeMusicRepository(),
    val player: PlayerRepository = FakePlayerRepository(),
    val privacy: PrivacyRepository = FakePrivacyRepository(),
)
