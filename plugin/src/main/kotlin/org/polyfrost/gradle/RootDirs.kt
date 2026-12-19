package org.polyfrost.gradle

import org.gradle.api.Project
import org.gradle.api.file.Directory

// isolated projects forbid reading another project's layout, so other projects go through Project.isolated
val Project.rootDirectory: Directory get() = isolated.rootProject.projectDirectory

// shortcut: assumes the root project keeps the default build directory, since other projects may not read it; share it through BuildState if a build ever changes it
val Project.rootBuildDirectory: Directory get() = rootDirectory.dir("build")
