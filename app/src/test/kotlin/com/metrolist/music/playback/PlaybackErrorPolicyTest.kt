package com.metrolist.music.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackErrorPolicyTest {
    private fun facts(
        errorCode: Int = UNKNOWN_CODE,
        causeErrorCode: Int? = null,
        httpResponseCode: Int? = null,
        messages: List<String> = emptyList(),
        causeIsConnectException: Boolean = false,
        causeIsUnknownHostException: Boolean = false,
    ) = PlaybackErrorFacts(
        errorCode = errorCode,
        causeErrorCode = causeErrorCode,
        httpResponseCode = httpResponseCode,
        messages = messages,
        causeIsConnectException = causeIsConnectException,
        causeIsUnknownHostException = causeIsUnknownHostException,
    )

    private fun classify(
        facts: PlaybackErrorFacts,
        hasNetwork: Boolean = true,
        retryLimitExceeded: Boolean = false,
    ) = classifyPlaybackErrorFacts(facts, hasNetwork, retryLimitExceeded)

    @Test
    fun retryLimitExceeded_isFinalFailure() {
        assertEquals(
            PlaybackErrorAction.FINAL_FAILURE,
            classify(facts(), retryLimitExceeded = true),
        )
    }

    @Test
    fun audioTrackError_recoversEvenOffline() {
        assertEquals(
            PlaybackErrorAction.AUDIO_RENDERER_RECOVER,
            classify(
                facts(errorCode = PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED),
                hasNetwork = false,
            ),
        )
    }

    @Test
    fun http416_isRangeRecover() {
        assertEquals(
            PlaybackErrorAction.RANGE_RECOVER,
            classify(facts(httpResponseCode = 416)),
        )
    }

    @Test
    fun pageReloadMessage_isPageReloadRecover() {
        assertEquals(
            PlaybackErrorAction.PAGE_RELOAD_RECOVER,
            classify(facts(messages = listOf("playback error: page needs to be reloaded"))),
        )
    }

    @Test
    fun http403_refreshesExpiredUrlEvenOffline() {
        // Specific-handler branches run before the no-network wait in the current ladder.
        assertEquals(
            PlaybackErrorAction.EXPIRED_URL_REFRESH,
            classify(facts(httpResponseCode = 403), hasNetwork = false),
        )
        assertEquals(
            PlaybackErrorAction.EXPIRED_URL_REFRESH,
            classify(facts(httpResponseCode = 410)),
        )
    }

    @Test
    fun fileNotFound_refreshesStream() {
        assertEquals(
            PlaybackErrorAction.FILE_NOT_FOUND_REFRESH,
            classify(facts(errorCode = PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)),
        )
        assertEquals(
            PlaybackErrorAction.FILE_NOT_FOUND_REFRESH,
            classify(facts(causeErrorCode = PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)),
        )
    }

    @Test
    fun remoteError_refreshesStream() {
        assertEquals(
            PlaybackErrorAction.EXPIRED_URL_REFRESH,
            classify(facts(errorCode = PlaybackException.ERROR_CODE_REMOTE_ERROR)),
        )
    }

    @Test
    fun genericErrorWhileOffline_waitsForNetwork() {
        assertEquals(
            PlaybackErrorAction.WAIT_FOR_NETWORK,
            classify(facts(), hasNetwork = false),
        )
    }

    @Test
    fun networkErrorWhileConnected_retriesIo() {
        assertEquals(
            PlaybackErrorAction.GENERIC_IO_RETRY,
            classify(facts(errorCode = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)),
        )
        assertEquals(
            PlaybackErrorAction.GENERIC_IO_RETRY,
            classify(facts(causeIsConnectException = true)),
        )
        assertEquals(
            PlaybackErrorAction.GENERIC_IO_RETRY,
            classify(facts(causeIsUnknownHostException = true)),
        )
    }

    @Test
    fun streamClientError_switchesClient() {
        assertEquals(
            PlaybackErrorAction.STREAM_CLIENT_SWITCH,
            classify(facts(errorCode = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)),
        )
        assertEquals(
            PlaybackErrorAction.STREAM_CLIENT_SWITCH,
            classify(facts(errorCode = PlaybackException.ERROR_CODE_IO_UNSPECIFIED)),
        )
    }

    @Test
    fun unknownErrorOnline_isUnrecoverable() {
        assertEquals(
            PlaybackErrorAction.UNRECOVERABLE,
            classify(facts()),
        )
    }

    private companion object {
        const val UNKNOWN_CODE = 999_999
    }
}
