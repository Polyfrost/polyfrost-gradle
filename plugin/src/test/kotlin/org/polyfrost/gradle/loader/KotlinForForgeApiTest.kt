package org.polyfrost.gradle.loader

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.loader.KotlinForForgeApi

class KotlinForForgeApiTest {
    private val pom = """
        <project>
          <dependencies>
            <dependency>
              <groupId>org.jetbrains.kotlin</groupId>
              <artifactId>kotlin-reflect</artifactId>
              <version>2.3.0</version>
            </dependency>
            <dependency>
              <groupId>org.jetbrains.kotlin</groupId>
              <artifactId>kotlin-stdlib</artifactId>
              <version>2.4.21</version>
              <scope>compile</scope>
            </dependency>
          </dependencies>
        </project>
    """.trimIndent()

    @Test
    fun `reads the stdlib version and not a sibling artifact`() {
        assertEquals("2.4.21", KotlinForForgeApi.stdlibVersion(pom))
        assertNull(KotlinForForgeApi.stdlibVersion("<project/>"))
    }

    @Test
    fun `pins the api only when kotlin for forge bundles an older minor`() {
        assertNull(KotlinForForgeApi.apiVersion("2.4.21", "2.4.21"))
        assertNull(KotlinForForgeApi.apiVersion("2.4.0", "2.4.21"))
        assertNull(KotlinForForgeApi.apiVersion("2.5.0", "2.4.21"))
        assertEquals("2.3", KotlinForForgeApi.apiVersion("2.3.20", "2.4.21"))
        assertEquals("1.9", KotlinForForgeApi.apiVersion("1.9.24", "2.0.0"))
        assertNull(KotlinForForgeApi.apiVersion("unknown", "2.4.21"))
    }
}
