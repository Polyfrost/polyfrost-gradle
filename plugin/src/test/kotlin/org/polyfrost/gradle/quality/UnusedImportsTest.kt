package org.polyfrost.gradle.quality

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.quality.ImportUsage
import org.polyfrost.gradle.features.quality.SourceLanguage
import org.polyfrost.gradle.features.quality.UnusedImports

class UnusedImportsTest {
    private fun unused(source: String, language: SourceLanguage): List<String> =
        UnusedImports.scan(source.trimIndent(), language).filter(ImportUsage::unused).map(ImportUsage::name)

    private fun names(source: String, language: SourceLanguage): List<String> =
        UnusedImports.scan(source.trimIndent(), language).map(ImportUsage::name)

    @Test
    fun `java reports an import whose simple name never appears in code`() {
        val source = """
            package a;

            import java.util.List;
            import java.util.Map;

            class A {
                List<String> names;
            }
        """
        assertEquals(listOf("Map"), unused(source, SourceLanguage.JAVA))
    }

    @Test
    fun `java counts javadoc link see and throws references as uses`() {
        val source = """
            package a;

            import java.util.List;
            import java.util.Map;
            import java.util.Set;
            import java.io.IOException;

            /**
             * Wraps a {@link List} and a {@linkplain Map#get map lookup}.
             * @see Set
             * @throws IOException never
             */
            class A {}
        """
        assertEquals(emptyList<String>(), unused(source, SourceLanguage.JAVA))
    }

    @Test
    fun `java ignores names that only appear in plain comments and strings`() {
        val source = """
            package a;

            import java.util.List;
            import java.util.Map;

            class A {
                // List is mentioned here
                /* and Map here */
                String s = "List and Map";
                char c = 'M';
            }
        """
        assertEquals(listOf("List", "Map"), unused(source, SourceLanguage.JAVA))
    }

    @Test
    fun `java handles static imports of methods and fields`() {
        val source = """
            package a;

            import static java.lang.Math.max;
            import static java.lang.Math.min;
            import static java.lang.Math.PI;

            class A {
                double x = max(1, 2) * PI;
            }
        """
        assertEquals(listOf("min"), unused(source, SourceLanguage.JAVA))
    }

    @Test
    fun `java skips stonecutter commented imports and uses inside inactive blocks`() {
        val source = """
            package a;

            //? if >=1.21 {
            import java.util.List;
            //?} else {
            /*import java.util.ArrayList;
            *///?}
            //import java.util.Map;
            import java.util.Set;

            class A {
                //? if >=1.21 {
                List<String> names;
                //?} else {
                /*ArrayList<String> names;
                Set<String> other;
                *///?}
            }
        """
        assertEquals(listOf("List", "Set"), names(source, SourceLanguage.JAVA))
        assertEquals(listOf("Set"), unused(source, SourceLanguage.JAVA))
    }

    @Test
    fun `java uses the nested class name and skips wildcard imports`() {
        val source = """
            package a;

            import java.util.Map.Entry;
            import java.util.*;
            import static java.lang.Math.*;

            class A {
                Entry<String, String> e;
            }
        """
        assertEquals(listOf("Entry"), names(source, SourceLanguage.JAVA))
        assertEquals(emptyList<String>(), unused(source, SourceLanguage.JAVA))
    }

    @Test
    fun `java reports the line of each import`() {
        val source = """
            package a;

            import java.util.List;
            /* a
               b */ import java.util.Map;

            class A {}
        """
        val lines = UnusedImports.scan(source.trimIndent(), SourceLanguage.JAVA).associate { it.name to it.line }
        assertEquals(mapOf("List" to 3, "Map" to 5), lines)
    }

    @Test
    fun `java text blocks do not count as uses`() {
        val source = "package a;\n\nimport java.util.List;\n\nclass A {\n    String s = \"\"\"\n        List\n        \"\"\";\n}\n"
        assertEquals(listOf("List"), UnusedImports.scan(source, SourceLanguage.JAVA).filter { it.unused }.map { it.name })
    }

    @Test
    fun `kotlin reports unused imports and keeps used ones`() {
        val source = """
            package a

            import java.util.UUID
            import java.io.File

            fun id(): UUID = UUID.randomUUID()
        """
        assertEquals(listOf("File"), unused(source, SourceLanguage.KOTLIN))
    }

    @Test
    fun `kotlin checks the alias instead of the imported name`() {
        val source = """
            package a

            import java.io.File as JFile
            import java.util.UUID as Id

            fun f(file: JFile) = file
            fun g() = UUID
        """
        assertEquals(listOf("Id"), unused(source, SourceLanguage.KOTLIN))
    }

    @Test
    fun `kotlin never reports operator and delegate convention imports`() {
        val source = """
            package a

            import androidx.compose.runtime.getValue
            import androidx.compose.runtime.setValue
            import a.b.provideDelegate
            import a.b.invoke
            import a.b.plus
            import a.b.minusAssign
            import a.b.component1
            import a.b.component12
            import a.b.iterator
            import a.b.contains
            import a.b.compareTo
            import a.b.rangeTo
            import a.b.Unrelated

            class A
        """
        assertEquals(listOf("Unrelated"), unused(source, SourceLanguage.KOTLIN))
    }

    @Test
    fun `kotlin skips stonecutter commented imports and uses inside inactive blocks`() {
        val source = """
            package a

            //? if >=1.21 {
            import java.util.UUID
            //?} else {
            /*import java.io.File
            *///?}
            //import java.net.URI
            import java.util.Locale

            //? if >=1.21 {
            fun id(): UUID = UUID.randomUUID()
            //?} else {
            /*fun file(): File = File(Locale.ROOT.toString())
            *///?}
        """
        assertEquals(listOf("UUID", "Locale"), names(source, SourceLanguage.KOTLIN))
        assertEquals(listOf("Locale"), unused(source, SourceLanguage.KOTLIN))
    }

    @Test
    fun `kotlin counts kdoc references and string templates as uses`() {
        val source = """
            package a

            import java.util.UUID
            import java.io.File
            import java.util.Locale
            import java.net.URI

            /** Returns a [UUID]. */
            fun f() = "url: http://example.com ${'$'}{File.separator}"
            fun g() = "${'$'}Locale"
        """
        assertEquals(listOf("URI"), unused(source, SourceLanguage.KOTLIN))
    }

    @Test
    fun `kotlin comment markers inside strings do not hide later uses`() {
        val source = """
            package a

            import java.io.File

            val url = "https://example.com/*"
            val f = File("x")
        """
        assertEquals(emptyList<String>(), unused(source, SourceLanguage.KOTLIN))
    }

    @Test
    fun `kotlin handles backticked names and skips wildcards`() {
        val source = """
            package a

            import a.b.`when`
            import a.b.`unusedThing`
            import java.util.*

            val x = `when`()
        """
        assertEquals(listOf("when", "unusedThing"), names(source, SourceLanguage.KOTLIN))
        assertEquals(listOf("unusedThing"), unused(source, SourceLanguage.KOTLIN))
    }

    @Test
    fun `kotlin nested block comments are skipped as a whole`() {
        val source = """
            package a

            import java.io.File

            /* outer /* inner */ File still in a comment */
            val x = 1
        """
        assertEquals(listOf("File"), unused(source, SourceLanguage.KOTLIN))
    }
}
