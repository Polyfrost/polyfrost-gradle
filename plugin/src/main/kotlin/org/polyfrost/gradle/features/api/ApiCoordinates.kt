package org.polyfrost.gradle.features.api

object ApiCoordinates {
    const val GROUP = "org.polyfrost"
    const val SOURCE_SET = "api"
    const val PUBLICATION = "api"
    const val ABI_DIR = "abi"
    const val INTEGRATION_PREFIX = "integration."

    fun apiArtifactId(modId: String, mcVersion: String, loader: String): String = "$modId-api-$mcVersion-$loader"

    fun modArtifactId(modId: String, mcVersion: String, loader: String): String = "$modId-$mcVersion-$loader"

    fun abiDump(node: String): String = "$ABI_DIR/$node.api"

    fun integrationKey(modId: String): String = "$INTEGRATION_PREFIX$modId"

    fun entrypoint(modId: String): String = "$modId:integration"
}
