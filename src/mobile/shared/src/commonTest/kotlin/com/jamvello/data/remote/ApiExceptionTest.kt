package com.jamvello.data.remote

import com.jamvello.data.Failure
import com.jamvello.data.FailureReason
import kotlin.test.Test
import kotlin.test.assertEquals

class ApiExceptionTest {
    private fun failure(code: String, message: String = "Because") = ApiException(code, message = message).failure

    /** The server's own words are not translated, so they are only passed on when the app has none. */
    @Test
    fun knownCodesBecomeReasonsWithoutTheServersMessage() {
        val reasons = mapOf(
            ApiException.NETWORK to FailureReason.NETWORK,
            ApiException.BAD_RESPONSE to FailureReason.BAD_RESPONSE,
            "UNAUTHENTICATED" to FailureReason.UNKNOWN_ACCOUNT,
            "NOT_FOUND" to FailureReason.UNAVAILABLE,
            "PLAYLIST_FULL" to FailureReason.PLAYLIST_FULL,
            "VALIDATION_ERROR" to FailureReason.INVALID_DETAILS,
            "CONFLICT" to FailureReason.ALREADY_TAKEN,
            "MEDIA_NOT_CONFIGURED" to FailureReason.MISSING_AUDIO,
            "MEDIA_SIGNING_NOT_CONFIGURED" to FailureReason.MISSING_AUDIO,
            "TRACK_UNAVAILABLE" to FailureReason.MISSING_AUDIO,
        )
        assertEquals(reasons.mapValues { Failure(it.value) }, reasons.mapValues { failure(it.key) })
    }

    @Test
    fun otherCodesKeepTheServersMessage() {
        assertEquals(Failure(FailureReason.OTHER, "Because"), failure("DATABASE_UNAVAILABLE"))
        assertEquals(Failure(FailureReason.OTHER, "Because"), failure("SOMETHING_NEW"))
    }

    @Test
    fun aBlankMessageIsLeftOut() {
        assertEquals(Failure(FailureReason.OTHER), failure("SOMETHING_NEW", ""))
        assertEquals(Failure(FailureReason.OTHER), failure("SOMETHING_NEW", "  "))
    }
}
