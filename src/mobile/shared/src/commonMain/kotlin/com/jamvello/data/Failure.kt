package com.jamvello.data

/** Why something went wrong. The UI chooses the words. */
enum class FailureReason {
    NETWORK,
    BAD_RESPONSE,
    UNKNOWN_ACCOUNT,
    UNAVAILABLE,
    PLAYLIST_FULL,
    INVALID_DETAILS,
    ALREADY_TAKEN,
    MISSING_AUDIO,
    PLAYBACK,

    /** Music was started from outside the app, which has to run to find the audio. */
    APP_CLOSED,
    OTHER,
}

/** [serverMessage] is the server's own explanation, kept only when the app has no words for the problem. */
data class Failure(val reason: FailureReason, val serverMessage: String? = null)
