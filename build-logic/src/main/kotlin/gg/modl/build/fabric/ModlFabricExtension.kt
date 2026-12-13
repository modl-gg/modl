package gg.modl.build.fabric

import org.gradle.api.provider.ListProperty

interface ModlFabricExtension {
    val families: ListProperty<String>
}
