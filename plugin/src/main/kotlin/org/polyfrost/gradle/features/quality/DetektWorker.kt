package org.polyfrost.gradle.features.quality

import dev.detekt.gradle.Detekt
import org.gradle.api.Project
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.workers.WorkQueue
import org.gradle.workers.WorkerExecutor
import org.polyfrost.gradle.DaemonArgs

/**
 * Gives Detekt's worker process enough memory, and runs one Detekt task at a time.
 *
 * Kotlin's analysis drops its caches when the heap is full and then resolves the same code again, so in Gradle's default
 * worker heap of 512 MB a big mod takes several times as long, or runs out of memory.
 */
object DetektWorker {
    const val HEAP = "2g"

    // shortcut: Detekt can't set its worker's heap, use its maxHeapSize once https://github.com/detekt/detekt/pull/9926 is released
    const val EXECUTOR_FIELD = "workerExecutor"

    private const val LIMIT = "polyfrostDetekt"

    fun configure(project: Project) {
        // inside the daemon there's no worker to give more memory
        if (project.providers.gradleProperty(DaemonArgs.DETEKT_WORKER_PROPERTY).orNull != "true") return
        val limit = project.gradle.sharedServices.registerIfAbsent(LIMIT, DetektLimit::class.java) {
            maxParallelUsages.set(1)
        }
        project.tasks.withType(Detekt::class.java).configureEach {
            // crashes at random, since Kotlin's class lookup isn't thread-safe: https://github.com/detekt/detekt/issues/9121
            parallel.set(false)
            usesService(limit)
            doFirst {
                val field = Detekt::class.java.getDeclaredField(EXECUTOR_FIELD)
                field.isAccessible = true
                field.set(this, RoomyWorkerExecutor(field.get(this) as WorkerExecutor))
            }
        }
    }
}

abstract class DetektLimit : BuildService<BuildServiceParameters.None>

private class RoomyWorkerExecutor(private val delegate: WorkerExecutor) : WorkerExecutor by delegate {
    override fun processIsolation(): WorkQueue = delegate.processIsolation { forkOptions { maxHeapSize = DetektWorker.HEAP } }
}
