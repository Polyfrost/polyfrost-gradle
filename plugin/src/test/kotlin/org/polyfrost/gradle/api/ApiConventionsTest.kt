package org.polyfrost.gradle.api

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.RuleCatalog
import org.polyfrost.gradle.features.api.ApiCoordinates
import org.polyfrost.gradle.features.api.ApiRules

class ApiConventionsTest {
    @Test
    fun `api coordinates follow the mod publication naming`() {
        assertEquals("polysprint-api-26.3-fabric", ApiCoordinates.apiArtifactId("polysprint", "26.3", "fabric"))
        assertEquals("polysprint-26.3-fabric", ApiCoordinates.modArtifactId("polysprint", "26.3", "fabric"))
    }

    @Test
    fun `each node has its own abi dump under abi`() {
        assertEquals("abi/1.8.9-ornithe.api", ApiCoordinates.abiDump("1.8.9-ornithe"))
        assertEquals("abi/26.3-fabric.api", ApiCoordinates.abiDump("26.3-fabric"))
    }

    @Test
    fun `the integration entrypoint is named after the provider`() {
        assertEquals("polynametag:integration", ApiCoordinates.entrypoint("polynametag"))
    }

    @Test
    fun `polyfrostRules documents the integration entrypoint convention`() {
        val rule = checkNotNull(RuleCatalog.find(ApiRules.ENTRYPOINT)) { "polyfrostRules has no ${ApiRules.ENTRYPOINT}" }
        assertTrue(rule.summary.contains("\"<modid>:integration\""), rule.summary)
        assertTrue(rule.fix.contains("getEntrypointContainers"), rule.fix)
    }

    @Test
    fun `every api rule is in the catalog with a fix`() {
        ApiRules.all.forEach { rule ->
            assertEquals(rule, RuleCatalog.find(rule.id))
            assertTrue(rule.fix.isNotBlank(), rule.id)
        }
    }
}
