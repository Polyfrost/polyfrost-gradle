package org.polyfrost.gradle

import org.gradle.api.Project
import org.polyfrost.gradle.features.ApiFeature
import org.polyfrost.gradle.features.BetaFeature
import org.polyfrost.gradle.features.ChangelogFeature
import org.polyfrost.gradle.features.CheckLifecycleFeature
import org.polyfrost.gradle.features.CoreFeature
import org.polyfrost.gradle.features.FormatFeature
import org.polyfrost.gradle.features.MixinsFeature
import org.polyfrost.gradle.features.PublishFeature
import org.polyfrost.gradle.features.QualityFeature
import org.polyfrost.gradle.features.ReleaseTagFeature
import org.polyfrost.gradle.features.TestFeature
import org.polyfrost.gradle.features.ValidationFeature

interface Feature {
    val name: String

    val rules: List<Rule> get() = emptyList()

    fun apply(project: Project, ext: PolyfrostExtension, ctx: ModContext) {}

    fun applyRoot(project: Project, ext: PolyfrostRootExtension) {}
}

object Features {
    val all: List<Feature> = listOf(
        CoreFeature,
        MixinsFeature,
        BetaFeature,
        PublishFeature,
        ChangelogFeature,
        ReleaseTagFeature,
        QualityFeature,
        FormatFeature,
        CheckLifecycleFeature,
        ValidationFeature,
        TestFeature,
        ApiFeature,
    )
}
