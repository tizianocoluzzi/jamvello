package com.jamvello.data.remote

import com.jamvello.data.Failure
import com.jamvello.data.FailureReason

/** A request that did not succeed. [code] comes from the server, or is one of the constants below. */
class ApiException(val code: String, val status: Int? = null, message: String, cause: Throwable? = null) :
    Exception(message, cause) {

    /** Worth repeating without asking the user. "Not configured" errors last until someone fixes the server. */
    val isTemporary: Boolean get() = code == NETWORK || code in TEMPORARY

    /** The server works, but has no playable file for this song. */
    val isMissingAudio: Boolean get() = code in MISSING_AUDIO

    /** What the UI needs to explain the problem. */
    val failure: Failure
        get() = when (code) {
            NETWORK -> Failure(FailureReason.NETWORK)
            BAD_RESPONSE -> Failure(FailureReason.BAD_RESPONSE)
            "UNAUTHENTICATED" -> Failure(FailureReason.UNKNOWN_ACCOUNT)
            "NOT_FOUND" -> Failure(FailureReason.UNAVAILABLE)
            "PLAYLIST_FULL" -> Failure(FailureReason.PLAYLIST_FULL)
            "VALIDATION_ERROR" -> Failure(FailureReason.INVALID_DETAILS)
            "CONFLICT" -> Failure(FailureReason.ALREADY_TAKEN)
            in MISSING_AUDIO -> Failure(FailureReason.MISSING_AUDIO)
            else -> Failure(FailureReason.OTHER, message?.takeIf { it.isNotBlank() })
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
