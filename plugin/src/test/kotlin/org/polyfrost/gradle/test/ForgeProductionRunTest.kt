package org.polyfrost.gradle.test

import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.test.LauncherJson
import org.polyfrost.gradle.features.test.LauncherLibrary
import org.polyfrost.gradle.features.test.MarkerStream

class ForgeProductionRunTest {
    private val version = JsonParser.parseString(
        """
        {
          "arguments": {
            "game": ["--username", "${'$'}{auth_player_name}", {"rules": [{"action": "allow", "features": {"is_demo_user": true}}], "value": "--demo"}],
            "jvm": [
              {"rules": [{"action": "allow", "os": {"name": "osx"}}], "value": ["-XstartOnFirstThread"]},
              {"rules": [{"action": "allow", "os": {"arch": "x86"}}], "value": ["-Xss1M"]},
              "-Djava.library.path=${'$'}{natives_directory}",
              "-cp",
              "${'$'}{classpath}"
            ]
          },
          "libraries": [
            {"name": "a:b:1", "downloads": {"artifact": {"path": "a/b/1/b-1.jar", "url": "https://x/b.jar", "sha1": "00"}}},
            {"name": "a:c:1:natives-windows", "rules": [{"action": "allow", "os": {"name": "windows"}}], "downloads": {"artifact": {"path": "a/c/1/c-1-natives-windows.jar", "url": "https://x/c.jar", "sha1": "01"}}},
            {"name": "org.example:lib:2.0:extra@zip"}
          ]
        }
        """.trimIndent(),
    ).asJsonObject

    @Test
    fun `rules pick the libraries and arguments for this os`() {
        assertEquals(
            listOf(LauncherLibrary("a/b/1/b-1.jar", "https://x/b.jar", "00"), LauncherLibrary("org/example/lib/2.0/lib-2.0-extra.zip", null, null)),
            LauncherJson.libraries(version, "linux", false),
        )
        assertEquals(3, LauncherJson.libraries(version, "windows", false).size)
        assertEquals(listOf("-XstartOnFirstThread", "-Djava.library.path=\${natives_directory}", "-cp", "\${classpath}"), LauncherJson.arguments(version, "jvm", "osx", false))
        assertEquals(listOf("-Xss1M", "-Djava.library.path=\${natives_directory}", "-cp", "\${classpath}"), LauncherJson.arguments(version, "jvm", "windows", true))
        assertEquals(listOf("--username", "\${auth_player_name}"), LauncherJson.arguments(version, "game", "windows", false))
    }

    @Test
    fun `placeholders are replaced and unknown ones are kept`() {
        assertEquals("-p /libs/a.jar;/libs/b.jar \${unknown}", LauncherJson.substitute("-p \${library_directory}/a.jar\${classpath_separator}\${library_directory}/b.jar \${unknown}", mapOf("library_directory" to "/libs", "classpath_separator" to ";")))
    }

    @Test
    fun `os names follow the launcher's names`() {
        assertEquals("windows", LauncherJson.osName("Windows 11"))
        assertEquals("osx", LauncherJson.osName("Mac OS X"))
        assertEquals("linux", LauncherJson.osName("Linux"))
        assertTrue(LauncherJson.is32Bit("x86"))
        assertFalse(LauncherJson.is32Bit("amd64"))
    }

    @Test
    fun `the marker stream passes output through and spots the success line`() {
        val target = ByteArrayOutputStream()
        val stream = MarkerStream(target, "[polyfrost-smoke] done")
        stream.write("loading\n[polyfrost-smoke] do".toByteArray())
        assertFalse(stream.seen)
        stream.write("ne\nbye".toByteArray())
        stream.flush()
        assertTrue(stream.seen)
        assertEquals("loading\n[polyfrost-smoke] done\nbye", target.toString(Charsets.UTF_8))
    }
}
