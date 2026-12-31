package org.polyfrost.gradle

import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.polyfrost.gradle.features.FormatFeature
import org.polyfrost.gradle.features.lifecycle.PolyCheckReportTask

enum class CheckTier { NODE, SOURCE }

object PolyCheck {
    const val GROUP = "polyfrost"
    const val CHECK = "polyCheck"
    const val FIX = "polyFix"
    const val NODE_CHECK = "polyCheckNode"
    const val NODE_FIX = "polyFixNode"
    const val SOURCE_CHECK = "polyCheckSource"
    const val SOURCE_FIX = "polyFixSource"
    const val REPORT = "polyCheckReport"
    const val ALL_NODES_PROPERTY = "polyfrost.allNodes"
    const val SOURCE_SCOPE = "source"
    const val REPORTS_DIR = "polyfrost"
    const val SARIF_CATEGORY_ENV = "POLYFROST_SARIF_CATEGORY"

    fun check(project: Project, task: TaskProvider<out Task>, tier: CheckTier) {
        wire(project, task, tier, NODE_CHECK, SOURCE_CHECK)
        task.configure { finalizedBy(":$REPORT") }
        reportIfScheduled(project, task.name, problemsFile(project, task.name), sarifFile(project, task.name))
    }

    // isolated projects let a project look up only its own tasks in the task graph
    fun reportIfScheduled(project: Project, taskName: String, vararg files: RegularFile) {
        val path = "${project.path.removeSuffix(":")}:$taskName"
        val state = BuildState.of(project)
        // a disabled check keeps the files of its last run
        project.gradle.taskGraph.whenReady {
            if (hasTask(path) && project.tasks.getByName(taskName).enabled) state.checkReports.addAll(files)
        }
    }

    fun fix(project: Project, task: TaskProvider<out Task>, tier: CheckTier) =
        wire(project, task, tier, NODE_FIX, SOURCE_FIX)

    fun scope(project: Project): String = if (project == project.rootProject) SOURCE_SCOPE else pathScope(project.path)

    private fun pathScope(path: String): String = path.removePrefix(":").replace(':', '.')

    fun problemsFile(project: Project, taskName: String): RegularFile =
        project.rootBuildDirectory.file("$REPORTS_DIR/problems/${scope(project)}/$taskName.json")

    fun sarifFile(project: Project, taskName: String): RegularFile =
        project.rootBuildDirectory.file("$REPORTS_DIR/sarif/${scope(project)}/$taskName.sarif")

    fun registerNode(project: Project) {
        project.tasks.register(NODE_CHECK) {
            group = GROUP
            description = "Runs every Polyfrost check for this Minecraft version."
        }
        project.tasks.register(NODE_FIX) {
            group = GROUP
            description = "Applies every automatic Polyfrost fix for this Minecraft version."
        }
    }

    fun registerRoot(root: Project, nodes: Provider<List<String>>, active: Provider<String>) {
        val selected = root.provider {
            selectNodes(nodes.get(), active.orNull, allNodesRequested(root))
        }
        val state = BuildState.of(root)
        val others = root.provider {
            state.requireEveryProject(root)
            state.checkedProjects.sorted()
        }
        val sourceCheck = root.tasks.register(SOURCE_CHECK) {
            group = GROUP
            description = "Runs the Polyfrost checks that read the shared sources once."
        }
        val sourceFix = root.tasks.register(SOURCE_FIX) {
            group = GROUP
            description = "Applies the Polyfrost fixes that edit the shared sources."
        }
        val reports = root.rootBuildDirectory.dir(REPORTS_DIR)
        val report = root.tasks.register(REPORT, PolyCheckReportTask::class.java) {
            group = GROUP
            description = "Prints one line per problem found by the Polyfrost checks of this build and merges their SARIF reports."
            rootDir.set(root.layout.projectDirectory)
            this.reports.from(root.provider { state.checkReports.toList() })
            githubActions.set(root.providers.environmentVariable("GITHUB_ACTIONS").map { it.toBoolean() }.orElse(false))
            sarifCategory.set(root.providers.environmentVariable(SARIF_CATEGORY_ENV))
            sarifOutput.set(reports.file("polyfrost.sarif"))
            summaryOutput.set(reports.file("summary.txt"))
        }
        root.gradle.taskGraph.whenReady {
            val kotlin = hasTask(":${FormatFeature.SPOTLESS_CHECK}")
            val java = hasTask(":${FormatFeature.SPOTLESS_JAVA_CHECK}")
            report.configure {
                if (kotlin) spotlessDir.set(root.layout.buildDirectory.dir("spotless-clean/spotlessKotlin"))
                if (java) spotlessJavaDir.set(root.layout.buildDirectory.dir("spotless-clean/spotlessJava"))
            }
        }
        root.tasks.register(CHECK) {
            group = GROUP
            description = "Runs the Polyfrost checks for the active version and the shared sources (every version on CI)."
            dependsOn(sourceCheck)
            dependsOn(selected.map { list -> list.map { ":$it:$NODE_CHECK" } })
            dependsOn(others.map { paths -> paths.map { "$it:$NODE_CHECK" } })
            finalizedBy(report)
        }
        root.tasks.register(FIX) {
            group = GROUP
            description = "Applies the Polyfrost fixes for the active version and the shared sources (every version on CI)."
            dependsOn(sourceFix)
            dependsOn(selected.map { list -> list.map { ":$it:$NODE_FIX" } })
            dependsOn(others.map { paths -> paths.map { "$it:$NODE_FIX" } })
        }
    }

    fun registerStandalone(project: Project) {
        val root = project.rootProject
        val state = BuildState.of(project)
        // a root without a Polyfrost plugin gets these tasks from its first subproject, which isolated projects forbid
        if ((project == root || state.rootPlugins.isEmpty()) && root.tasks.findByName(CHECK) == null) {
            registerRoot(root, root.provider { emptyList<String>() }, root.provider { "" })
        }
        if (project == root) return
        registerNode(project)
        state.checkedProjects.add(project.path)
    }

    fun selectNodes(nodes: List<String>, active: String?, allNodes: Boolean): List<String> = when {
        allNodes -> nodes
        active != null && active in nodes -> listOf(active)
        else -> nodes
    }

    fun allNodesRequested(project: Project): Boolean {
        val flag = PolyProperties.get(project, ALL_NODES_PROPERTY)?.toBoolean() ?: false
        val ci = project.providers.environmentVariable("CI").orNull?.toBoolean() ?: false
        return flag || ci
    }

    private fun wire(project: Project, task: TaskProvider<out Task>, tier: CheckTier, node: String, source: String) {
        when (tier) {
            CheckTier.NODE -> project.tasks.named(node) { dependsOn(task) }
            CheckTier.SOURCE -> {
                require(project == project.rootProject) {
                    "Source-tier task ${task.name} must be registered on the Stonecutter root project, not ${project.path}. " +
                        "Register it from Feature.applyRoot."
                }
                project.tasks.named(source) { dependsOn(task) }
            }
        }
    }
}
