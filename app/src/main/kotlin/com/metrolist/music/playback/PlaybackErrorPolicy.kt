/**
 * MuSicX Project (C) 2026
 * Credits to Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.playback

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import java.net.ConnectException
import java.net.UnknownHostException

/**
 * Recovery actions for playback errors, mirroring the ladder previously inline in
 * `MusicService.onPlayerError`. Execution (handlers, cache clears, retries) stays in
 * the service; this file only classifies.
 */
enum class PlaybackErrorAction {
    /** This media item exhausted its per-song retry limit. */
    FINAL_FAILURE,

    AUDIO_RENDERER_RECOVER,
    RANGE_RECOVER,
    PAGE_RELOAD_RECOVER,

    /** Expired/forbidden stream URL (403/410); remote playback errors land here too (same handler). */
    EXPIRED_URL_REFRESH,
    FILE_NOT_FOUND_REFRESH,
    WAIT_FOR_NETWORK,
    GENERIC_IO_RETRY,
    STREAM_CLIENT_SWITCH,

    /** No specific recovery matched; caller decides skip vs stop. */
    UNRECOVERABLE,
}

/** Primitive error facts extracted from a [PlaybackException] so classification is unit-testable without a player. */
data class PlaybackErrorFacts(
    val errorCode: Int,
    val causeErrorCode: Int?,
    val httpResponseCode: Int?,
    val messages: List<String>,
    val causeIsConnectException: Boolean,
    val causeIsUnknownHostException: Boolean,
)

fun classifyPlaybackError(
    error: PlaybackException,
    hasNetwork: Boolean,
    retryLimitExceeded: Boolean,
): PlaybackErrorAction = classifyPlaybackErrorFacts(error.toFacts(), hasNetwork, retryLimitExceeded)

fun classifyPlaybackErrorFacts(
    facts: PlaybackErrorFacts,
    hasNetwork: Boolean,
    retryLimitExceeded: Boolean,
): PlaybackErrorAction {
    if (retryLimitExceeded) return PlaybackErrorAction.FINAL_FAILURE
    if (isAudioRendererError(facts)) return PlaybackErrorAction.AUDIO_RENDERER_RECOVER
    if (isRangeNotSatisfiableError(facts)) return PlaybackErrorAction.RANGE_RECOVER
    if (isPageReloadError(facts)) return PlaybackErrorAction.PAGE_RELOAD_RECOVER
    if (isExpiredUrlError(facts)) return PlaybackErrorAction.EXPIRED_URL_REFRESH
    if (isFileNotFoundError(facts)) return PlaybackErrorAction.FILE_NOT_FOUND_REFRESH
    if (isRemotePlaybackError(facts)) return PlaybackErrorAction.EXPIRED_URL_REFRESH
    if (!hasNetwork) return PlaybackErrorAction.WAIT_FOR_NETWORK
    if (isNetworkRelatedError(facts)) return PlaybackErrorAction.GENERIC_IO_RETRY
    if (isStreamClientError(facts)) return PlaybackErrorAction.STREAM_CLIENT_SWITCH
    return PlaybackErrorAction.UNRECOVERABLE
}

private fun PlaybackException.toFacts(): PlaybackErrorFacts {
    var cause: Throwable? = this.cause
    var httpResponseCode: Int? = null
    while (cause != null) {
        if (cause is HttpDataSource.InvalidResponseCodeException) {
            httpResponseCode = cause.responseCode
            break
        }
        cause = cause.cause
    }
    return PlaybackErrorFacts(
        errorCode = errorCode,
        causeErrorCode = (this.cause as? PlaybackException)?.errorCode,
        httpResponseCode = httpResponseCode,
        messages =
            listOfNotNull(
                message,
                this.cause?.message,
                this.cause?.cause?.message,
            ).map { it.lowercase() },
        causeIsConnectException = this.cause is ConnectException,
        causeIsUnknownHostException = this.cause is UnknownHostException,
    )
}

private fun isExpiredUrlError(facts: PlaybackErrorFacts): Boolean =
    facts.httpResponseCode == 403 || facts.httpResponseCode == 410

private fun isRangeNotSatisfiableError(facts: PlaybackErrorFacts): Boolean =
    facts.httpResponseCode == 416

private fun isPageReloadError(facts: PlaybackErrorFacts): Boolean {
    val reloadKeywords =
        listOf(
            "page needs to be reloaded",
            "pagina deve essere ricaricata",
            "la pagina deve essere ricaricata",
            "page must be reloaded",
            "reload",
            "ricaricata",
        )
    return reloadKeywords.any { keyword -> facts.messages.any { it.contains(keyword) } }
}

private fun isNetworkRelatedError(facts: PlaybackErrorFacts): Boolean {
    // Don't treat specific errors as network errors - they need special handling
    if (isExpiredUrlError(facts) || isRangeNotSatisfiableError(facts) || isPageReloadError(facts)) {
        return false
    }
    return facts.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
        facts.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
        facts.causeIsConnectException ||
        facts.causeIsUnknownHostException ||
        facts.causeErrorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
}

private fun isAudioRendererError(facts: PlaybackErrorFacts): Boolean =
    facts.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
        facts.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
        facts.causeErrorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
        facts.causeErrorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED

private fun isFileNotFoundError(facts: PlaybackErrorFacts): Boolean =
    facts.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
        facts.causeErrorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND

private fun isRemotePlaybackError(facts: PlaybackErrorFacts): Boolean =
    facts.errorCode == PlaybackException.ERROR_CODE_REMOTE_ERROR

private fun isStreamClientError(facts: PlaybackErrorFacts): Boolean =
    facts.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
        facts.errorCode == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ||
        facts.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
        facts.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
        facts.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
        facts.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
        facts.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
