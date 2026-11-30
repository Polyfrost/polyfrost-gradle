package org.polyfrost.gradle.features

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.tasks.SourceSetContainer
import org.polyfrost.gradle.Feature
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.PolyfrostExtension
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.features.api.ApiCoordinates
import org.polyfrost.gradle.features.api.ApiRules
import org.polyfrost.gradle.features.api.ApiSetup
import org.polyfrost.gradle.features.api.IntegrationSetup

object ApiFeature : Feature {
    override val name: String = "api"

    override val rules: List<Rule> = ApiRules.all

    override fun apply(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        ext.whenApiEnabled { ApiSetup.configure(project, this, ctx) }
        IntegrationSetup.configure(project, ext, ctx)
        project.afterEvaluate {
            val sourceSets = extensions.getByType(SourceSetContainer::class.java)
            if (ext.apiEnabled.get() && sourceSets.findByName(ApiCoordinates.SOURCE_SET) == null) {
                throw GradleException(
                    "[polyfrost:${ApiRules.DIRECT_FLAG}] polyfrost.apiEnabled is true on $path, but the API source set was never set up. " +
                        "Call api() inside polyfrost { } instead of setting apiEnabled.",
                )
            }
        }
    }
}
