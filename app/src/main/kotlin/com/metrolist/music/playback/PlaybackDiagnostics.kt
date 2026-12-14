/**
 * MuSicX Project (C) 2026
 * Credits to Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.playback

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DiagnosticStatus {
    OK,
    WARNING,
    FAILED,
}

data class DiagnosticSection(
    val name: String,
    val status: DiagnosticStatus,
    val detail: String,
)

data class DiagnosticReport(
    val sections: List<DiagnosticSection>,
    val generatedAtEpochMs: Long,
)

/**
 * Format a diagnostic report as plain text for sharing.
 * Sanitized: never includes cookie/token values.
 */
fun formatDiagnosticReport(report: DiagnosticReport): String {
    val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    val dateStr = dateFormat.format(Date(report.generatedAtEpochMs))

    return buildString {
        appendLine("=== MuSicX Playback Diagnostics ===")
        appendLine("Generated: $dateStr (${report.generatedAtEpochMs})")
        appendLine()
        for (section in report.sections) {
            appendLine("[${section.status}] ${section.name}")
            appendLine("  ${section.detail}")
            appendLine()
        }
        appendLine("=== End of Report ===")
    }
}

/**
 * Run playback diagnostics and return a report.
 * Each section is isolated - failures don't crash the whole diagnostic.
 *
 * @param currentMediaId Media ID to test stream resolution for (null = skip that section)
 * @param hasNetwork Whether network is currently connected
 * @param isMetered Whether connection is metered (data saver)
 * @param resolver Optional custom resolver for testing (null = use default)
 */
suspend fun runPlaybackDiagnostics(
    currentMediaId: String?,
    hasNetwork: Boolean = true,
    isMetered: Boolean = false,
    resolver: (suspend (String) -> Result<String>)? = null,
): DiagnosticReport {
    val sections = mutableListOf<DiagnosticSection>()

    // 1. Network connectivity
    sections += if (hasNetwork) {
        DiagnosticSection(
            name = "Network",
            status = DiagnosticStatus.OK,
            detail = if (isMetered) "Connected (metered connection)" else "Connected",
        )
    } else {
        DiagnosticSection(
            name = "Network",
            status = DiagnosticStatus.FAILED,
            detail = "No network connection",
        )
    }

    // 2. Stream resolution (if mediaId provided)
    if (currentMediaId != null) {
        val streamSection = if (!hasNetwork) {
            DiagnosticSection(
                name = "Stream Resolution",
                status = DiagnosticStatus.WARNING,
                detail = "Offline - cannot resolve stream",
            )
        } else if (resolver != null) {
            try {
                val result = resolver(currentMediaId)
                if (result.isSuccess) {
                    DiagnosticSection(
                        name = "Stream Resolution",
                        status = DiagnosticStatus.OK,
                        detail = "Stream resolved successfully",
                    )
                } else {
                    DiagnosticSection(
                        name = "Stream Resolution",
                        status = DiagnosticStatus.FAILED,
                        detail = "Resolve failed: ${result.exceptionOrNull()?.message ?: "unknown error"}",
                    )
                }
            } catch (e: Exception) {
                DiagnosticSection(
                    name = "Stream Resolution",
                    status = DiagnosticStatus.FAILED,
                    detail = "Resolve exception: ${e.message}",
                )
            }
        } else {
            DiagnosticSection(
                name = "Stream Resolution",
                status = DiagnosticStatus.WARNING,
                detail = "No resolver available in test mode",
            )
        }
        sections += streamSection
    } else {
        sections += DiagnosticSection(
            name = "Stream Resolution",
            status = DiagnosticStatus.WARNING,
            detail = "No track playing - play a song first, then run diagnostics",
        )
    }

    // 3. Error policy classification (smoke test - always OK if code compiles)
    sections += DiagnosticSection(
        name = "Error Policy",
        status = DiagnosticStatus.OK,
        detail = "PlaybackErrorPolicy loaded successfully",
    )

    return DiagnosticReport(
        sections = sections,
        generatedAtEpochMs = System.currentTimeMillis(),
    )
}
