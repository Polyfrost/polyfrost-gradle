package org.polyfrost.gradle.api

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.api.IntegrationMetadata

class IntegrationMetadataTest {
    private val modJson = """
        {
          "schemaVersion": 1,
          "id": "example",
          "depends": { "fabricloader": ">=0.19.3", "evergreenhud": ">=2.0.0" },
          "suggests": { "polynametag": "*" }
        }
    """.trimIndent()

    @Test
    fun `matching depends and suggests pass`() {
        val problems = IntegrationMetadata.problems(modJson, mapOf("evergreenhud" to false, "polynametag" to true))
        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun `an optional integration listed under depends fails with the fix`() {
        val problems = IntegrationMetadata.problems(modJson, mapOf("evergreenhud" to true))
        val message = problems.single()
        assertTrue(message.contains("[polyfrost:api.integration-depends]"), message)
        assertTrue(message.contains("Move evergreenhud to \"suggests\""), message)
    }

    @Test
    fun `a required integration missing from depends fails and notes a soft listing`() {
        val problems = IntegrationMetadata.problems(modJson, mapOf("polynametag" to false))
        val message = problems.single()
        assertTrue(message.contains("does not list polynametag under \"depends\""), message)
        assertTrue(message.contains("only under \"recommends\" or \"suggests\""), message)
        assertTrue(message.contains("integration(\"polynametag\", optional = true)"), message)
    }

    @Test
    fun `an optional integration that is not listed anywhere passes`() {
        assertEquals(emptyList<String>(), IntegrationMetadata.problems(modJson, mapOf("chatting" to true)))
    }

    @Test
    fun `no integrations never parse the file`() {
        assertEquals(emptyList<String>(), IntegrationMetadata.problems("not json", emptyMap()))
    }
}
