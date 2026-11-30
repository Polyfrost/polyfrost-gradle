package org.polyfrost.gradle.features.test

import org.polyfrost.gradle.McVersions

enum class TestPlatform(val loader: String, val bootstrapTemplate: String, val log4jStub: Boolean) {
    FABRIC("fabric", "TestBootstrap-mojang.java.txt", false),
    ORNITHE("ornithe", "TestBootstrap-feather.java.txt", true),
    ;

    companion object {
        const val FIRST_MOJANG_MAPPED = "1.14.4"
        const val ORNITHE_VERSION = "1.8.9"

        fun of(loader: String, mcVersion: String): TestPlatform? = when (loader) {
            FABRIC.loader -> FABRIC.takeIf { McVersions.compare(mcVersion, FIRST_MOJANG_MAPPED) >= 0 }
            ORNITHE.loader -> ORNITHE.takeIf { mcVersion == ORNITHE_VERSION }
            else -> null
        }

        private const val FABRIC_AND_ORNITHE = "Fabric $FIRST_MOJANG_MAPPED or newer and Ornithe $ORNITHE_VERSION"

        fun unsupported(feature: String, loader: String, mcVersion: String, fix: String, supported: String = FABRIC_AND_ORNITHE): String =
            "$feature is not supported on $loader yet (Minecraft $mcVersion). " +
                "polyfrost-gradle only knows how to run it on $supported. $fix"

        fun unsupportedTests(loader: String, mcVersion: String): String = unsupported(
            "The generated MixinTest",
            loader,
            mcVersion,
            "Set polyfrost { tests { mixinTest = false } } for this node.",
        )

        fun unsupportedSmoke(task: String, loader: String, mcVersion: String): String = unsupported(
            task,
            loader,
            mcVersion,
            "Do not run $task for this node.",
            "Fabric $FIRST_MOJANG_MAPPED or newer, Ornithe $ORNITHE_VERSION and Forge 1.20.1",
        )
    }
}
