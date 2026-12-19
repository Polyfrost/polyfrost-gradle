package org.polyfrost.gradle.test

import org.gradle.api.artifacts.ModuleDependency
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.TestFeature

class RuntimeModCopiesTest {
    @Test
    fun `transitive copies keep a mod dependency that opted out of transitivity non-transitive`() {
        val project = ProjectBuilder.builder().build()
        project.configurations.create("modImplementation")
        project.dependencies.add("modImplementation", "org.example:leaky:1.0").let { (it as ModuleDependency).isTransitive = false }
        project.dependencies.add("modImplementation", "org.example:normal:1.0")

        val copies = TestFeature.runtimeModCopies(project, transitive = true).filterIsInstance<ModuleDependency>()

        assertEquals(mapOf("leaky" to false, "normal" to true), copies.associate { it.name to it.isTransitive })
    }
}
