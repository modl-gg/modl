package gg.modl.build.mods

import org.gradle.api.provider.ListProperty

interface ModAdapterExtension {
    val families: ListProperty<String>

    companion object {
        const val NAME = "modlAdapter"
    }
}
