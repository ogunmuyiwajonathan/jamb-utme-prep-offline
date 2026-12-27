package com.example.data.remote

import java.io.IOException

/**
 * Turns any exception caught around an AI call into a sentence a student can act on.
 * Raw exception text (host names, HTTP codes, JSON, stack detail) must never reach the UI;
 * messages this app authored itself (e.g. "Enter an API key first.") pass through unchanged.
 */
fun Throwable.toStudentFacingAiMessage(): String {
    val raw = message?.trim().orEmpty()
    return when {
        this is IOException -> studentFacingAiFailureMessage(AiFailureKind.NETWORK)
        raw.isBlank() -> studentFacingAiFailureMessage(AiFailureKind.UNKNOWN)
        looksLikeTechnicalDetail(raw) -> studentFacingAiFailureMessage(AiFailureKind.UNKNOWN)
        else -> raw
    }
}

private fun looksLikeTechnicalDetail(message: String): Boolean {
    val lower = message.lowercase()
    return TECHNICAL_MARKERS.any { lower.contains(it) }
}

private val TECHNICAL_MARKERS = listOf(
    "http",
    "exception",
    "socket",
    "timeout",
    "timed out",
    "resolve host",
    "failed to connect",
    "connection refused",
    "network is unreachable",
    "broken pipe",
    "econn",
    "json",
    "nullpointer",
    "ssl",
    "certificate",
    "okhttp",
    "retrofit",
    "status code",
    "response code",
    "unknownhost"
)
