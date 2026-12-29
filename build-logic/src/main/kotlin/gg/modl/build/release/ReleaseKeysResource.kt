package gg.modl.build.release

object ReleaseKeysResource {
    const val DIRECTORY = "gg/modl/update"
    const val FILE_NAME = "release-keys.txt"
    const val PATH = "$DIRECTORY/$FILE_NAME"
    const val SOURCE = "libs/update-protocol/src/main/resources/$PATH"
    const val RUNTIME_LAYOUT_CLASS = "gg.modl.update.release.ReleaseKeysLayout"

    val RUNTIME_LAYOUT_CONSTANTS = mapOf("RESOURCE" to "/$PATH")
}
