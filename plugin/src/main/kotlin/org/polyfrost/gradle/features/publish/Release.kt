package org.polyfrost.gradle.features.publish

import dev.kikugie.stonecutter.controller.StonecutterControllerExtension
import java.io.File
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.Task
import org.polyfrost.gradle.BuildState
import org.polyfrost.gradle.Catalog
import org.polyfrost.gradle.ModLoader
import org.polyfrost.gradle.PolyProperties

data class ReleaseProblem(val rule: String, val message: String, val fix: String) {
    fun format(): String = "[polyfrost:$rule] $message -> $fix"
}

object Release {
    const val PREFLIGHT_TASK = "releasePreflight"
    const val TAG_TASK = "tagRelease"
    const val BRANCH_PROPERTY = "polyfrost.release.branch"
    const val NO_PUSH_PROPERTY = "polyfrost.release.noPush"
    const val TOML = "stonecutter.properties.toml"

    const val GIT = "release.git"
    const val DIRTY = "release.dirty-tree"
    const val NOT_ON_DEFAULT = "release.not-on-default"
    const val TAG_TAKEN = "release.tag-taken"
    const val MISSING_SECTION = "release.missing-section"
    const val UNRELEASED = "release.unreleased-entries"
    const val PUBLISH_FAILED = "release.publish-failed"
    const val MISSING_TOKEN = "publish.missing-token"
    const val RENAMED_PROPERTY = "publish.renamed-property"

    fun tagName(version: String): String = "v$version"

    fun flag(project: Project, name: String): Boolean =
        PolyProperties.get(project, name)?.let { !it.equals("false", ignoreCase = true) } ?: false

    fun rootLookup(project: Project): (String) -> String? {
        val file = project.rootDir.resolve(TOML)
        if (!file.isFile) return { null }
        val catalog = Catalog.parse(file.readText(Charsets.UTF_8))
        return { key -> catalog.string(key) }
    }

    fun modVersion(root: Project): String = rootLookup(root)("mod.version")
        ?: throw GradleException("$TOML has no mod.version. Add mod.version = \"...\" at the top of the file.")

    fun releaseLookup(root: Project): (String) -> String? {
        val toml = rootLookup(root)
        return { key -> toml(key) ?: root.providers.gradleProperty(key).orNull }
    }

    /**
     * Finds the release IDs of a mod build in [local], then in the Gradle properties. CurseForge has no Ornithe loader,
     * so it's turned off for a mod that has only Ornithe [nodes].
     */
    fun modLookup(project: Project, nodes: Collection<String>, local: (String) -> String?): (String) -> String? = { key ->
        when {
            key == CURSEFORGE_ID && nodes.isNotEmpty() && nodes.all { ModLoader.ofNode(it) == ModLoader.ORNITHE } -> ""
            else -> local(key) ?: project.providers.gradleProperty(key).orNull
        }
    }

    fun rootModLookup(root: Project): (String) -> String? {
        val controller = root.extensions.getByType(StonecutterControllerExtension::class.java)
        return modLookup(root, controller.versions.map { it.project }, rootLookup(root))
    }

    /**
     * Whether this build was started to publish something other than to the local Maven repository.
     */
    fun requested(project: Project): Boolean = project.gradle.startParameter.taskNames
        .map { it.substringAfterLast(':') }
        .any { it.startsWith("publish") && !it.endsWith("ToMavenLocal") }

    private fun tagRequested(project: Project): Boolean =
        project.gradle.startParameter.taskNames.any { it.substringAfterLast(':') == TAG_TASK }

    fun standaloneVersion(root: Project): String {
        val declared = releaseLookup(root)("mod.version")?.trim()
        val project = root.version.toString().takeIf { it.isNotBlank() && it != Project.DEFAULT_VERSION }
        if (declared != null && project != null && declared != project) {
            throw GradleException(
                "mod.version is $declared but the root project's version is $project, so the release and its jars would disagree. Set only one of them, or make them match.",
            )
        }
        return declared ?: project ?: throw GradleException(
            "org.polyfrost.release needs the version being released. Set mod.version in gradle.properties or $TOML, or set version in the root project.",
        )
    }

    fun standaloneModId(project: Project, lookup: (String) -> String?): String =
        lookup("mod.id") ?: BuildState.of(project).rootModId?.orNull ?: project.rootProject.name

    fun targets(project: Project, local: (String) -> String?): PublishTargets {
        val properties = PolyProperties.of(project)
        return PublishTargets.resolve(
            local,
            properties::get,
            flag(project, PublishTargets.DRY_RUN_PROPERTY),
            properties::key,
            // the login is only looked up for a release, not for every build
            { if (requested(project) || tagRequested(project)) GithubCli.token(project) else null },
        )
    }

    fun warnSkipped(task: Task, uploads: Collection<Upload>) {
        uploads.mapNotNull { it.skipped }.distinct().sorted().forEach { reason ->
            val problem = ReleaseProblem(
                MISSING_TOKEN,
                reason,
                "To finish the release, set it, for example in the user gradle.properties, or run gh auth login for GitHub, and run the same command again. It uploads only what is missing.",
            )
            task.logger.warn("warning: ${problem.format()}")
        }
    }

    fun warnRenamedProperties(root: Project) {
        val properties = PolyProperties.of(root)
        PublishTargets.RENAMED_PROPERTIES.forEach { (old, new) ->
            if (root.providers.gradleProperty(old).isPresent && properties[new] == null) {
                val problem = ReleaseProblem(
                    RENAMED_PROPERTY,
                    "The Gradle property $old is no longer read, so it does not count as set.",
                    "Rename it to ${properties.key(new)} in the user gradle.properties.",
                )
                root.logger.warn("warning: ${problem.format()}")
            }
        }
    }

    fun sectionProblems(changelog: File, version: String): List<ReleaseProblem> {
        val heading = "## [$version] - YYYY-MM-DD"
        if (!changelog.isFile) {
            return listOf(
                ReleaseProblem(
                    MISSING_SECTION,
                    "There is no ${changelog.name}, so version $version has no \"## [$version] - \" section.",
                    "Create ${changelog.name} in Keep a Changelog format with a \"$heading\" section.",
                ),
            )
        }
        val section = KeepAChangelog.parse(changelog.readText(Charsets.UTF_8)).section(version)
            ?: return listOf(
                ReleaseProblem(
                    MISSING_SECTION,
                    "${changelog.name} has no \"## [$version] - \" section for the version being released.",
                    "Add \"$heading\" with the release notes, or run ./gradlew patchChangelog to turn [Unreleased] into it.",
                ),
            )
        return buildList {
            if (section.date == null) {
                add(
                    ReleaseProblem(
                        MISSING_SECTION,
                        "\"## ${section.heading}\" on line ${section.line} has no release date.",
                        "Write the heading as \"$heading\".",
                    ),
                )
            }
            if (section.isEmpty) {
                add(
                    ReleaseProblem(
                        MISSING_SECTION,
                        "The ## [$version] section on line ${section.line} is empty.",
                        "List the changes under ### Added, ### Changed, ### Fixed or another Keep a Changelog category.",
                    ),
                )
            }
        }
    }

    private fun unreleasedProblems(changelog: File, version: String): List<ReleaseProblem> {
        if (!changelog.isFile) return emptyList()
        val section = KeepAChangelog.parse(changelog.readText(Charsets.UTF_8)).sections.firstOrNull { it.unreleased }
        if (section == null || section.isEmpty) return emptyList()
        return listOf(
            ReleaseProblem(
                UNRELEASED,
                "[${KeepAChangelog.UNRELEASED}] on line ${section.line} still has entries, and the release notes of $version would leave them out.",
                "Raise mod.version and run ./gradlew patchChangelog, or move the entries into ## [$version].",
            ),
        )
    }

    fun preflight(dir: File, version: String, branchOverride: String?, branchKey: String = BRANCH_PROPERTY): List<ReleaseProblem> {
        val problems = mutableListOf<ReleaseProblem>()
        val git = Git(dir)
        if (!git.isRepository) {
            problems += ReleaseProblem(
                GIT,
                "$dir is not inside a git work tree, so the release cannot be checked or tagged.",
                "Release from a clone of the mod's repository.",
            )
        } else {
            gitProblems(git, version, branchOverride, branchKey, problems)
        }
        problems += sectionProblems(dir.resolve(KeepAChangelog.FILE), version)
        problems += unreleasedProblems(dir.resolve(KeepAChangelog.FILE), version)
        return problems
    }

    private fun gitProblems(
        git: Git,
        version: String,
        branchOverride: String?,
        branchKey: String,
        problems: MutableList<ReleaseProblem>,
    ) {
        val status = git.status()
        if (status.isNotEmpty()) {
            val shown = status.take(STATUS_LINES).joinToString(", ") { it.drop(3) }
            val more = if (status.size > STATUS_LINES) " and ${status.size - STATUS_LINES} more" else ""
            problems += ReleaseProblem(
                DIRTY,
                "The working tree has uncommitted changes: $shown$more.",
                "Commit, stash or remove them so the release matches a pushed commit.",
            )
        }
        val head = git.commitOf("HEAD")
        if (head == null) {
            problems += ReleaseProblem(GIT, "The repository has no commits yet.", "Commit and push the release first.")
            return
        }
        val branch = git.defaultBranch(branchOverride)
        if (branch == null) {
            problems += ReleaseProblem(
                NOT_ON_DEFAULT,
                "Could not find the default branch of origin.",
                "Run git remote set-head origin --auto, or pass -P$branchKey=<branch>.",
            )
        } else {
            val remoteBranch = "origin/$branch"
            when {
                git.commitOf("refs/remotes/$remoteBranch") == null -> problems += ReleaseProblem(
                    NOT_ON_DEFAULT,
                    "$remoteBranch does not exist in this clone.",
                    "Run git fetch origin, or pass -P$branchKey=<branch> if the default branch is not $branch.",
                )
                !git.isAncestor(head, "refs/remotes/$remoteBranch") -> problems += ReleaseProblem(
                    NOT_ON_DEFAULT,
                    "HEAD ${head.take(SHORT_SHA)} is not on $remoteBranch, so the release would not match the published source.",
                    "Push the commit to $branch (or merge it there), run git fetch origin, then release from that commit.",
                )
            }
        }
        val tag = tagName(version)
        val tagged = git.tagCommit(tag)
        if (tagged != null && tagged != head) {
            problems += ReleaseProblem(
                TAG_TAKEN,
                "Tag $tag already points at ${tagged.take(SHORT_SHA)}, not at HEAD ${head.take(SHORT_SHA)}.",
                "Bump the version for a new release, or check out ${tagged.take(SHORT_SHA)} to republish $tag.",
            )
        }
    }

    fun remoteTagProblems(dir: File, version: String): List<ReleaseProblem> {
        val git = Git(dir)
        val head = git.commitOf("HEAD") ?: return emptyList()
        val tag = tagName(version)
        val result = git.run("ls-remote", "--tags", "origin", "refs/tags/$tag", "refs/tags/$tag^{}")
        if (!result.ok) {
            return listOf(
                ReleaseProblem(
                    TAG_TAKEN,
                    "Could not ask origin whether $tag already exists: ${result.err.ifBlank { result.out }.trim()}",
                    "Check that origin is reachable, since tagRelease pushes $tag there after the uploads.",
                ),
            )
        }
        val refs = result.out.lines().mapNotNull { line ->
            line.split('\t').takeIf { it.size == 2 }?.let { (sha, ref) -> ref.trim() to sha.trim() }
        }.toMap()
        val remote = refs["refs/tags/$tag^{}"] ?: refs["refs/tags/$tag"] ?: return emptyList()
        if (remote == head) return emptyList()
        return listOf(
            ReleaseProblem(
                TAG_TAKEN,
                "origin already has tag $tag at ${remote.take(SHORT_SHA)}, not at HEAD ${head.take(SHORT_SHA)}.",
                "Bump the version for a new release, or run git fetch --tags origin and check out ${remote.take(SHORT_SHA)} to republish $tag.",
            ),
        )
    }

    fun tag(
        dir: File,
        version: String,
        message: String,
        push: Boolean,
        log: (String) -> Unit,
        noPushKey: String = NO_PUSH_PROPERTY,
    ) {
        val git = Git(dir)
        val tag = tagName(version)
        val head = git.head()
        var existing = git.tagCommit(tag)
        var fromOrigin = false
        if (existing == null && push && git.run("fetch", "--no-tags", "origin", "refs/tags/$tag:refs/tags/$tag").ok) {
            existing = git.tagCommit(tag)
            fromOrigin = existing != null
        }
        when {
            existing == null -> {
                val result = git.run("tag", "-a", "--cleanup=verbatim", "-F", "-", tag, head, input = message.trimEnd() + "\n")
                if (!result.ok) throw GradleException("git tag $tag failed: ${result.err.ifBlank { result.out }}")
                log("Created annotated tag $tag at ${head.take(SHORT_SHA)}.")
            }
            existing == head -> log("Tag $tag already points at HEAD ${head.take(SHORT_SHA)}; not creating it again.")
            else -> throw GradleException(
                ReleaseProblem(
                    TAG_TAKEN,
                    "Tag $tag already points at ${existing.take(SHORT_SHA)}, not at HEAD ${head.take(SHORT_SHA)}.",
                    "Bump the version for a new release; tagRelease never moves an existing tag.",
                ).format(),
            )
        }
        if (fromOrigin) {
            log("$tag is already on origin at HEAD; not pushing it again.")
            return
        }
        if (!push) {
            log("Not pushing $tag: pushing is off (release { push = false } or -P$noPushKey).")
            return
        }
        val result = git.run("push", "origin", "refs/tags/$tag")
        if (!result.ok) {
            throw GradleException(
                "git push origin refs/tags/$tag failed: ${result.err.ifBlank { result.out }}. " +
                    "The tag exists locally; push it by hand with git push origin refs/tags/$tag once the problem is fixed.",
            )
        }
        log("Pushed $tag to origin.")
    }

    private const val CURSEFORGE_ID = "publish.curseforge"
    private const val STATUS_LINES = 10
    private const val SHORT_SHA = 10
}
