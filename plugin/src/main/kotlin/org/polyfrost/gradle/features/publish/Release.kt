package org.polyfrost.gradle.features.publish

import java.io.File
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.polyfrost.gradle.Catalog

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
    const val PUBLISH_FAILED = "release.publish-failed"

    fun tagName(version: String): String = "v$version"

    fun flag(project: Project, name: String): Boolean =
        project.providers.gradleProperty(name).orNull?.let { !it.equals("false", ignoreCase = true) } ?: false

    fun rootLookup(root: Project): (String) -> String? {
        val file = root.file(TOML)
        if (!file.isFile) return { null }
        val catalog = Catalog.parse(file.readText(Charsets.UTF_8))
        return { key -> catalog.string(key) }
    }

    fun modVersion(root: Project): String = rootLookup(root)("mod.version")
        ?: throw GradleException("$TOML has no mod.version. Add mod.version = \"...\" at the top of the file.")

    fun standaloneLookup(root: Project): (String) -> String? {
        val toml = rootLookup(root)
        return { key -> toml(key) ?: root.providers.gradleProperty(key).orNull }
    }

    fun standaloneVersion(root: Project): String = standaloneLookup(root)("mod.version")
        ?: root.version.toString().takeIf { it.isNotBlank() && it != Project.DEFAULT_VERSION }
        ?: throw GradleException(
            "org.polyfrost.release needs the version being released. Set mod.version in gradle.properties or $TOML, or set version in the root project.",
        )

    fun targets(project: Project, local: (String) -> String?): PublishTargets = PublishTargets.resolve(
        local,
        { project.providers.gradleProperty(it).orNull },
        flag(project, PublishTargets.DRY_RUN_PROPERTY),
    )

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

    fun preflight(dir: File, version: String, branchOverride: String?): List<ReleaseProblem> {
        val problems = mutableListOf<ReleaseProblem>()
        val git = Git(dir)
        if (!git.isRepository) {
            problems += ReleaseProblem(
                GIT,
                "$dir is not inside a git work tree, so the release cannot be checked or tagged.",
                "Release from a clone of the mod's repository.",
            )
        } else {
            gitProblems(git, version, branchOverride, problems)
        }
        problems += sectionProblems(dir.resolve(KeepAChangelog.FILE), version)
        return problems
    }

    private fun gitProblems(git: Git, version: String, branchOverride: String?, problems: MutableList<ReleaseProblem>) {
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
                "Run git remote set-head origin --auto, or pass -P$BRANCH_PROPERTY=<branch>.",
            )
        } else {
            val remoteBranch = "origin/$branch"
            when {
                git.commitOf("refs/remotes/$remoteBranch") == null -> problems += ReleaseProblem(
                    NOT_ON_DEFAULT,
                    "$remoteBranch does not exist in this clone.",
                    "Run git fetch origin, or pass -P$BRANCH_PROPERTY=<branch> if the default branch is not $branch.",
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
                "Bump mod.version in $TOML for a new release, or check out ${tagged.take(SHORT_SHA)} to republish $tag.",
            )
        }
    }

    fun tag(dir: File, version: String, message: String, push: Boolean, log: (String) -> Unit) {
        val git = Git(dir)
        val tag = tagName(version)
        val head = git.head()
        val existing = git.tagCommit(tag)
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
                    "Bump mod.version in $TOML for a new release; tagRelease never moves an existing tag.",
                ).format(),
            )
        }
        if (!push) {
            log("Not pushing $tag: pushing is off (release { push = false } or -P$NO_PUSH_PROPERTY).")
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

    private const val STATUS_LINES = 10
    private const val SHORT_SHA = 10
}
