package org.polyfrost.gradle.test

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.test.ProcessSummary
import org.polyfrost.gradle.features.test.RunningClients

class RunningClientsTest {
    private val gradle = ProcessSummary(1, "C:\\jdk\\bin\\java.exe", listOf("org.gradle.launcher.daemon.bootstrap.GradleDaemon"))
    private val launcher = ProcessSummary(2, "C:\\Program Files\\Minecraft\\runtime\\bin\\javaw.exe", emptyList())
    private val devClient = ProcessSummary(3, "/usr/lib/jvm/bin/java", listOf("-cp", "x", "net.fabricmc.loader.impl.launch.knot.KnotClient"))

    @Test
    fun `javaw and game main classes count as running clients`() {
        assertEquals(listOf(launcher, devClient), RunningClients.find(listOf(gradle, launcher, devClient), self = 99))
    }

    @Test
    fun `the current process is never reported`() {
        assertEquals(emptyList<ProcessSummary>(), RunningClients.find(listOf(launcher), self = 2))
    }

    @Test
    fun `the message says how to launch anyway`() {
        val message = RunningClients.message("prodSmokeTest", listOf(launcher))
        assertTrue("pid 2 javaw.exe" in message, message)
        assertTrue("-Ppolyfrost.smoke.force=true" in message, message)
    }
}
