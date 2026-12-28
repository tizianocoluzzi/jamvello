package com.jamvello.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.jamvello.data.Failure
import com.jamvello.data.FailureReason
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.failure_already_taken
import jamvello.shared.generated.resources.failure_app_closed
import jamvello.shared.generated.resources.failure_bad_response
import jamvello.shared.generated.resources.failure_invalid_details
import jamvello.shared.generated.resources.failure_missing_audio
import jamvello.shared.generated.resources.failure_missing_audio_test_sounds
import jamvello.shared.generated.resources.failure_network
import jamvello.shared.generated.resources.failure_other
import jamvello.shared.generated.resources.failure_playback
import jamvello.shared.generated.resources.failure_playlist_full
import jamvello.shared.generated.resources.failure_unavailable
import jamvello.shared.generated.resources.failure_unknown_account
import jamvello.shared.generated.resources.nearby_song_suggested
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/** False in production, where messages must not mention developer options. Provided by `App`. */
internal val LocalHasDeveloperOptions = staticCompositionLocalOf { false }

private fun FailureReason.resource(hasDeveloperOptions: Boolean): StringResource = when (this) {
    FailureReason.NETWORK -> Res.string.failure_network
    FailureReason.BAD_RESPONSE -> Res.string.failure_bad_response
    FailureReason.UNKNOWN_ACCOUNT -> Res.string.failure_unknown_account
    FailureReason.UNAVAILABLE -> Res.string.failure_unavailable
    FailureReason.PLAYLIST_FULL -> Res.string.failure_playlist_full
    FailureReason.INVALID_DETAILS -> Res.string.failure_invalid_details
    FailureReason.ALREADY_TAKEN -> Res.string.failure_already_taken
    FailureReason.MISSING_AUDIO ->
        if (hasDeveloperOptions) Res.string.failure_missing_audio_test_sounds else Res.string.failure_missing_audio
    FailureReason.PLAYBACK -> Res.string.failure_playback
    FailureReason.APP_CLOSED -> Res.string.failure_app_closed
    FailureReason.OTHER -> Res.string.failure_other
}

/** The server's own words are used only when the app has none for this failure. */
private val Failure.serverText: String?
    get() = serverMessage?.takeIf { reason == FailureReason.OTHER && it.isNotBlank() }

@Composable
fun Failure.text(): String = serverText ?: stringResource(reason.resource(LocalHasDeveloperOptions.current))

/** For the snackbar, which is shown from outside the composition. */
suspend fun Message.loadText(hasDeveloperOptions: Boolean): String = when (this) {
    is Message.Failed -> failure.serverText ?: getString(failure.reason.resource(hasDeveloperOptions))
    is Message.SongSuggested -> getString(Res.string.nearby_song_suggested, songTitle, neighbourName)
}
