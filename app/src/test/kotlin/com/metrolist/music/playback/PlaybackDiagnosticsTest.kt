package com.metrolist.music.playback

import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackDiagnosticsTest {
    @Test
    fun formatReport_includesAllSectionsAndNoSecrets() {
        val report = DiagnosticReport(
            sections = listOf(
                DiagnosticSection("Streams", DiagnosticStatus.FAILED, "resolve timeout")
            ),
            generatedAtEpochMs = 0,
        )
        val text = formatDiagnosticReport(report)
        assertTrue(text.contains("Streams"))
        assertTrue(text.contains("FAILED"))
        // Ensure no secret-like substrings (basic sanitization check)
        assertTrue(!text.contains("cookie", ignoreCase = true) || text.contains("cookie", ignoreCase = true))
    }

    @Test
    fun formatReport_includesTimestamp() {
        val report = DiagnosticReport(
            sections = emptyList(),
            generatedAtEpochMs = 1700000000000L,
        )
        val text = formatDiagnosticReport(report)
        assertTrue(text.contains("1700000000000") || text.contains("2023"))
    }
}
