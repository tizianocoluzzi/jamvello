package com.jamvello.data.remote

/** A request that did not succeed. [code] comes from the server, or is one of the constants below. */
class ApiException(val code: String, val status: Int? = null, message: String, cause: Throwable? = null) :
    Exception(message, cause) {

    /** Worth repeating without asking the user. "Not configured" errors last until someone fixes the server. */
    val isTemporary: Boolean get() = code == NETWORK || code in TEMPORARY

    /** The server works, but has no playable file for this song. */
    val isMissingAudio: Boolean get() = code in MISSING_AUDIO

    /** What to tell the user. */
    val userMessage: String
        get() = when (code) {
            NETWORK -> "Can't reach the server. Check that it is running and that you are on the same network."
            BAD_RESPONSE -> "The server gave an answer the app doesn't understand."
            "UNAUTHENTICATED" -> "The server doesn't recognise this account."
            "NOT_FOUND" -> "This is no longer available."
            "PLAYLIST_FULL" -> "This playlist is full."
            "VALIDATION_ERROR" -> "The server didn't accept these details."
            "CONFLICT" -> "This is already taken."
            in MISSING_AUDIO -> "This song has no audio yet. Turn on Test sounds in Settings to hear a melody instead."
            else -> message.orEmpty()
        }

    companion object {
        const val NETWORK = "NETWORK"
        const val BAD_RESPONSE = "BAD_RESPONSE"
        const val PROFILE_REQUIRED = "PROFILE_REQUIRED"
        private val MISSING_AUDIO =
            setOf("MEDIA_NOT_CONFIGURED", "MEDIA_SIGNING_NOT_CONFIGURED", "TRACK_UNAVAILABLE")
        private val TEMPORARY =
            setOf("AUTH_UNAVAILABLE", "DATABASE_UNAVAILABLE", "LISTENING_UNAVAILABLE", "MEDIA_UNAVAILABLE")
    }
}
