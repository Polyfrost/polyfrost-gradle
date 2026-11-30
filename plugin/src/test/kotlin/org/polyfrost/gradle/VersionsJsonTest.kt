package org.polyfrost.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class VersionsJsonTest {
    @Test
    fun `node names become a compact json array in order`() {
        assertEquals(
            """["1.8.9-ornithe","1.21.11-fabric","26.3-fabric"]""",
            VersionsJson.of(listOf("1.8.9-ornithe", "1.21.11-fabric", "26.3-fabric")),
        )
    }

    @Test
    fun `no nodes is an empty array`() {
        assertEquals("[]", VersionsJson.of(emptyList()))
    }
}
