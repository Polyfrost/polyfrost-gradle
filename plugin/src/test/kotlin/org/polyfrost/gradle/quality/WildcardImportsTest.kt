package org.polyfrost.gradle.quality

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.quality.WildcardImports

class WildcardImportsTest {
    private fun lines(source: String): List<Int> = WildcardImports.find(source.trimIndent()).map { it.line }

    @Test
    fun `java wildcard and static wildcard imports are found`() {
        val source = """
            package a;

            import java.util.*;
            import static java.lang.Math.*;
            import java.util.List;
            import static java.lang.Math.max;
        """
        assertEquals(listOf(3, 4), lines(source))
    }

    @Test
    fun `kotlin wildcard imports are found`() {
        val source = """
            package a

            import kotlin.math.*
            import java.io.File
            import a.b.`c`.*
        """
        assertEquals(listOf(3, 5), lines(source))
    }

    @Test
    fun `stonecutter commented wildcard imports are found`() {
        val source = """
            package a;

            //? if <1.21 {
            /*import net.minecraft.client.*;
            *///?}
            //import net.minecraft.util.*;
            // import net.minecraft.world.*;
        """
        assertEquals(listOf(4, 6, 7), lines(source))
    }

    @Test
    fun `java imports inside a nested stonecutter block are found`() {
        val source = """
            package a;

            //? if neoforge {
            /*//? if >= 26.1 {
            /^import net.neoforged.neoforge.client.*;
            ^///?}
            *///?}
        """
        assertEquals(listOf(5), lines(source))
    }

    @Test
    fun `non import lines are ignored`() {
        val source = """
            package a

            val x = 1 // import a.*
            val s = "import a.*"
            fun f() = listOf(1).map { it * 2 }
        """
        assertEquals(emptyList<Int>(), lines(source))
    }

    @Test
    fun `the finding carries the trimmed import text`() {
        val found = WildcardImports.find("package a;\r\n\r\n    import java.util.*;\r\n").single()
        assertEquals(3, found.line)
        assertEquals("import java.util.*;", found.text)
    }
}
