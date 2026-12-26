package org.polyfrost.gradle.quality

import dev.detekt.gradle.Detekt
import org.gradle.workers.WorkerExecutor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.quality.DetektWorker

class DetektWorkerTest {
    @Test
    fun `Detekt still keeps its worker executor in the field the heap is set through`() {
        assertEquals(WorkerExecutor::class.java, Detekt::class.java.getDeclaredField(DetektWorker.EXECUTOR_FIELD).type)
    }
}
