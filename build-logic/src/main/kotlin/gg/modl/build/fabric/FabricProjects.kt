package gg.modl.build.fabric

import org.gradle.api.Plugin
import org.gradle.api.initialization.Settings

class FabricProjects : Plugin<Settings> {
    override fun apply(settings: Settings) {
        if (settings.providers.gradleProperty(SKIP_PROPERTY).map(String::toBoolean).getOrElse(false)) return
        settings.include("$FABRIC_PATH:$COMMON")
        adapterProjectNames(settings).forEach { settings.include("$FABRIC_PATH:$it") }
        settings.include("$FABRIC_PATH:$DISTRIBUTION")
    }

    private fun adapterProjectNames(settings: Settings): List<String> =
        settings.settingsDir.resolve(FABRIC_DIRECTORY).listFiles().orEmpty()
            .filter { it.isDirectory && FabricModLayout.ADAPTER_PROJECT_NAME.matches(it.name) && it.resolve(BUILD_FILE).isFile }
            .map { it.name }
            .sorted()

    private companion object {
        const val SKIP_PROPERTY = "modl.skipFabric"
        const val FABRIC_DIRECTORY = "minecraft/platforms/fabric"
        const val FABRIC_PATH = ":minecraft:platforms:fabric"
        const val COMMON = "common"
        const val DISTRIBUTION = "distribution"
        const val BUILD_FILE = "build.gradle.kts"
    }
}
