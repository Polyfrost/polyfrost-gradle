package org.polyfrost.gradle.lifecycle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.lifecycle.GitHooks

class GitHooksTest {
    private val line = GitHooks.line("")

    @Test
    fun `a missing or empty hook gets a new shell hook`() {
        assertEquals(GitHooks.Plan.Create("#!/bin/sh\n$line\n"), GitHooks.plan(null, line))
        assertEquals(GitHooks.Plan.Create("#!/bin/sh\n$line\n"), GitHooks.plan("  \n", line))
    }

    @Test
    fun `a shell hook keeps its contents with the line after the shebang`() {
        val plan = GitHooks.plan("#!/usr/bin/env bash\nset -e\nnpx lint-staged\n", line)
        assertEquals(GitHooks.Plan.Insert("#!/usr/bin/env bash\n$line\nset -e\nnpx lint-staged\n"), plan)
    }

    @Test
    fun `a hook without a shebang gets the line on top`() {
        assertEquals(GitHooks.Plan.Insert("$line\necho hi\n"), GitHooks.plan("echo hi\n", line))
    }

    @Test
    fun `crlf hooks stay crlf`() {
        assertEquals(GitHooks.Plan.Insert("#!/bin/sh\r\n$line\r\necho hi\r\n"), GitHooks.plan("#!/bin/sh\r\necho hi\r\n", line))
    }

    @Test
    fun `reinstalling replaces the managed line only`() {
        val old = "#!/bin/sh\nexec ./gradlew ${GitHooks.TASK}\necho after\n"
        assertEquals(GitHooks.Plan.Update("#!/bin/sh\n$line\necho after\n"), GitHooks.plan(old, line))
        val installed = GitHooks.plan("#!/bin/sh\necho hi\n", line).text
        assertEquals(GitHooks.Plan.Update(installed), GitHooks.plan(installed, line))
    }

    @Test
    fun `hooks in other languages and symlinks are wrapped`() {
        val python = GitHooks.plan("#!/usr/bin/env python3\nprint('hi')\n", line)
        assertTrue(python is GitHooks.Plan.Wrap, python.toString())
        assertTrue(python.text.startsWith("#!/bin/sh\n$line\n"), python.text)
        assertTrue("exec \"\$(dirname \"\$0\")/${GitHooks.CHAINED}\" \"\$@\"" in python.text, python.text)
        assertTrue(GitHooks.plan("#!/bin/sh\necho hi\n", line, symlink = true) is GitHooks.Plan.Wrap)
        assertEquals(GitHooks.Plan.Keep, GitHooks.plan("#!/bin/sh\n$line\n", line, symlink = true))
    }

    @Test
    fun `shell detection reads the interpreter`() {
        listOf("#!/bin/sh", "#!/bin/bash -e", "#!/usr/bin/env bash", "#!/usr/bin/env -S zsh", "echo no shebang").forEach {
            assertTrue(GitHooks.isShell(it), it)
        }
        listOf("#!/usr/bin/env python3", "#!/usr/bin/node", "#!/usr/bin/env -S node --flag").forEach {
            assertFalse(GitHooks.isShell(it), it)
        }
    }

    @Test
    fun `the line stops the commit when gradle fails and targets the gradle root`() {
        assertTrue(line.endsWith("|| exit \$?"), line)
        assertTrue("-- 'src/*.kt'" in line && "--relative" !in line && " cd " !in line, line)
        val nested = GitHooks.line("mods/it's")
        assertTrue("--relative='mods/it'\\''s/' -- 'mods/it'\\''s/src/*.kt'" in nested, nested)
        assertTrue("cd 'mods/it'\\''s' && exec ./gradlew" in nested, nested)
    }

    @Test
    fun `the hook passes the staged files under the build's property namespace`() {
        val namespaced = GitHooks.line("", "acme.format.files")
        assertTrue("\"-Pacme.format.files=\$files\"" in namespaced, namespaced)
    }
}
