package org.polyfrost.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DaemonArgsTest {
    @Test
    fun `the kotlin daemon keeps the configured heap and gets the idle gc flags`() {
        assertEquals(listOf("-Xmx8G") + DaemonArgs.gc, DaemonArgs.kotlinDaemon("-Xmx8G -XX:+UseParallelGC", emptyList()))
        assertEquals(listOf("-Xmx5G") + DaemonArgs.gc, DaemonArgs.kotlinDaemon(null, listOf("-Dfile.encoding=UTF-8", "-Xmx5G")))
        assertEquals(listOf("-Xmx4G") + DaemonArgs.gc, DaemonArgs.kotlinDaemon(null, emptyList()))
        assertEquals(listOf("-Xmx2G") + DaemonArgs.gc, DaemonArgs.kotlinDaemon("-Xmx2G -XX:G1PeriodicGCInterval=1", emptyList()))
    }

    @Test
    fun `missing lists the gc flags and the error prone flags the daemon lacks`() {
        assertEquals(emptyList<String>(), DaemonArgs.missing(DaemonArgs.gc, errorProneReady = true))
        assertEquals(DaemonArgs.gc, DaemonArgs.missing(listOf("-Xmx4G"), errorProneReady = true))
        assertEquals(DaemonArgs.errorProne, DaemonArgs.missing(DaemonArgs.gc, errorProneReady = false))
    }

    @Test
    fun `the warning prints the lines to put in gradle properties`() {
        val text = DaemonArgs.warning(DaemonArgs.gc, detektInDaemon = true, mirrorMissing = true, heap = "-Xmx5G")
        assertTrue("org.gradle.jvmargs=-Xmx5G -XX:+UseG1GC" in text, text)
        assertTrue("detekt.use.worker.api=true" in text, text)
        assertTrue("org.gradle.mirror.maven.settings=true" in text, text)
        val partial = DaemonArgs.warning(emptyList(), detektInDaemon = true, mirrorMissing = false, heap = "-Xmx4G")
        assertTrue("org.gradle.jvmargs" !in partial)
        assertTrue("org.gradle.mirror.maven.settings" !in partial)
    }
}
