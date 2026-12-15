package gg.modl.build.fabric

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.initialization.Settings

class FabricProjects : Plugin<Settings> {
    override fun apply(settings: Settings) {
        if (settings.providers.gradleProperty(SKIP_PROPERTY).map(String::toBoolean).getOrElse(false)) return
        val targets = FabricTargets.parse(settings.providers.fileContents(settings.layout.settingsDirectory.file(FabricTargets.FILE)).asText.get())
        val adapters = targets.map(FabricTargetSpec::projectName)
        val fabricDirectory = settings.settingsDir.resolve(FABRIC_DIRECTORY)
        adapters.filterNot { fabricDirectory.resolve(it).resolve(BUILD_FILE).isFile }.takeIf { it.isNotEmpty() }?.let { missing ->
            throw GradleException("${FabricTargets.FILE} lists Minecraft versions without an adapter build: add $FABRIC_DIRECTORY/<name>/$BUILD_FILE for $missing")
        }
        val strays = fabricDirectory.listFiles().orEmpty()
            .filter { it.isDirectory && it.name.startsWith(FabricModLayout.ADAPTER_PROJECT_PREFIX) && it.name !in adapters && it.resolve(BUILD_FILE).isFile }
            .map { it.name }
        if (strays.isNotEmpty()) {
            throw GradleException("$FABRIC_DIRECTORY holds adapter builds ${strays.sorted()} for Minecraft versions ${FabricTargets.FILE} does not list")
        }
        settings.include("$FABRIC_PATH:$COMMON")
        adapters.forEach { settings.include("$FABRIC_PATH:$it") }
        settings.include("$FABRIC_PATH:$DISTRIBUTION")
    }

    private companion object {
        const val SKIP_PROPERTY = "modl.skipFabric"
        const val FABRIC_DIRECTORY = "minecraft/platforms/fabric"
        const val FABRIC_PATH = ":minecraft:platforms:fabric"
        const val COMMON = "common"
        const val DISTRIBUTION = "distribution"
        const val BUILD_FILE = "build.gradle.kts"
    }
}
