package gg.modl.build.mods

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.initialization.Settings

class ModProjects : Plugin<Settings> {
    override fun apply(settings: Settings) {
        if (settings.providers.gradleProperty(ModLoader.SKIP_PROPERTY).map(String::toBoolean).getOrElse(false)) return
        settings.include(ModdedLayout.OUTER_PROJECT)
        ModLoader.entries.forEach { include(settings, it) }
    }

    private fun include(settings: Settings, loader: ModLoader) {
        val adapters = ModTargets.read(settings.providers, settings.layout.settingsDirectory, loader).map(ModTargetSpec::projectName)
        val directory = settings.settingsDir.resolve(loader.directory)
        adapters.filterNot { directory.resolve(it).resolve(BUILD_FILE).isFile }.takeIf { it.isNotEmpty() }?.let { missing ->
            throw GradleException("${loader.targetsFile} lists Minecraft versions without an adapter build: add ${loader.directory}/<name>/$BUILD_FILE for $missing")
        }
        val strays = directory.listFiles().orEmpty()
            .filter { it.isDirectory && it.name.startsWith(ModLoader.ADAPTER_PROJECT_PREFIX) && it.name !in adapters && it.resolve(BUILD_FILE).isFile }
            .map { it.name }
        if (strays.isNotEmpty()) {
            throw GradleException("${loader.directory} holds adapter builds ${strays.sorted()} for Minecraft versions ${loader.targetsFile} does not list")
        }
        loader.outerModules.forEach { settings.include(loader.modulePath(it)) }
        adapters.forEach { settings.include(loader.modulePath(it)) }
        settings.include(loader.distributionPath)
    }

    private companion object {
        const val BUILD_FILE = "build.gradle.kts"
    }
}
