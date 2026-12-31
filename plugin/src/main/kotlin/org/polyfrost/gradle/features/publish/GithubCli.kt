package org.polyfrost.gradle.features.publish

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import javax.inject.Inject
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.gradle.process.ExecOperations

/**
 * The token of the GitHub CLI's login, or no value when `gh` isn't installed or logged in.
 */
abstract class GithubCli : ValueSource<String, ValueSourceParameters.None> {
    @get:Inject
    abstract val exec: ExecOperations

    override fun obtain(): String? {
        val output = ByteArrayOutputStream()
        return try {
            val result = exec.exec {
                commandLine("gh", "auth", "token", "--hostname", "github.com")
                standardOutput = output
                errorOutput = OutputStream.nullOutputStream()
                isIgnoreExitValue = true
            }
            output.toString(Charsets.UTF_8).trim().takeIf { result.exitValue == 0 && it.isNotEmpty() }
        } catch (e: GradleException) {
            // gh isn't installed
            null
        }
    }

    companion object {
        fun token(project: Project): String? = project.providers.of(GithubCli::class.java) {}.orNull
    }
}
