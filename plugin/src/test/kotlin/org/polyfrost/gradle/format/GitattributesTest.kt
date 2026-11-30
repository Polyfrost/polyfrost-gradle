package org.polyfrost.gradle.format

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.format.Gitattributes

class GitattributesTest {
    private fun offenders(listing: String) = Gitattributes.offenders(Gitattributes.parse(listing.trimIndent()))

    @Test
    fun `lf and binary files are safe`() {
        val listing = """
            i/lf    w/crlf  attr/                 	build.gradle.kts
            i/-text w/-text attr/                 	gradle/wrapper/gradle-wrapper.jar
            i/lf    w/crlf  attr/                 	gradlew
            i/lf    w/crlf  attr/                 	gradlew.bat
            i/none  w/none  attr/                 	empty.txt
        """
        assertEquals(emptyList<String>(), offenders(listing))
    }

    @Test
    fun `crlf or mixed files in the index are unsafe`() {
        val listing = """
            i/crlf  w/crlf  attr/                 	src/main/kotlin/A.kt
            i/mixed w/mixed attr/                 	README.md
        """
        assertEquals(2, offenders(listing).size)
    }

    @Test
    fun `a binary-looking bat file would be forced to text`() {
        val listing = """
            i/-text w/-text attr/                 	gradlew.bat
        """
        assertTrue(offenders(listing).single().startsWith("gradlew.bat"))
    }

    @Test
    fun `paths with spaces survive parsing`() {
        val entry = Gitattributes.parse("i/lf    w/lf    attr/                 \tdocs/my file.md").single()
        assertEquals("docs/my file.md", entry.path)
        assertEquals("i/lf", entry.index)
    }

    @Test
    fun `the managed file is recognised through a crlf checkout`() {
        assertTrue(Gitattributes.isManaged(Gitattributes.render().replace("\n", "\r\n")))
    }
}
