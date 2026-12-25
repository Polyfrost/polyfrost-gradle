package org.polyfrost.gradle.publish

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.publish.ChangelogRequireEntry

class ChangelogRequireEntryTest {
    @Test
    fun `a line in the description gives the reason`() {
        val description = "## Description\r\n\r\nMoves a field.\r\n\r\nchangelog skipped:  already listed  \r\n\r\n## Checklist\r\n"
        assertEquals("already listed", ChangelogRequireEntry.skipReason(description))
    }

    @Test
    fun `a missing reason, the placeholder, a comment, or a mention in a sentence does not count`() {
        listOf(
            "",
            "Changelog skipped:\nThe next line",
            "Changelog skipped: <reason>",
            "<!-- No entry needed? Add this line:\nChangelog skipped: why\n-->",
            "I read about Changelog skipped: lines",
        ).forEach { assertNull(ChangelogRequireEntry.skipReason(it), it) }
    }
}
