package org.polyfrost.gradle.features.test

import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Task
import org.gradle.api.provider.Provider

data class ProcessSummary(val pid: Long, val command: String, val arguments: List<String>)

object RunningClients {
    const val FORCE_PROPERTY = "polyfrost.smoke.force"

    private val launchers = setOf("javaw", "javaw.exe")
    private val markers = listOf("net.fabricmc.loader.impl.launch.knot.KnotClient", "net.minecraft.client.main.Main")

    fun find(processes: List<ProcessSummary>, self: Long): List<ProcessSummary> = processes.filter { process ->
        process.pid != self &&
            (executable(process.command).lowercase() in launchers || process.arguments.any { arg -> markers.any { it in arg } })
    }

    fun current(): List<ProcessSummary> = ProcessHandle.allProcesses().map { handle ->
        val info = handle.info()
        ProcessSummary(handle.pid(), info.command().orElse(""), info.arguments().map { it.toList() }.orElse(emptyList()))
    }.toList()

    fun executable(command: String): String = command.substringAfterLast('/').substringAfterLast('\\')

    fun message(task: String, clients: List<ProcessSummary>, forceKey: String = FORCE_PROPERTY): String {
        val list = clients.joinToString(", ") { "pid ${it.pid} ${executable(it.command)}".trim() }
        return "$task did not launch Minecraft because another game client is already running ($list). " +
            "Close it and run $task again, or pass -P$forceKey=true to launch anyway."
    }
}

class HeavyLoadGuard(
    private val ci: Provider<Boolean>,
    private val force: Provider<Boolean>,
    private val forceKey: String = RunningClients.FORCE_PROPERTY,
) : Action<Task> {
    override fun execute(task: Task) {
        if (ci.get() || force.get()) return
        val clients = RunningClients.find(RunningClients.current(), ProcessHandle.current().pid())
        if (clients.isNotEmpty()) throw GradleException(RunningClients.message(task.name, clients, forceKey))
    }
}
