package gg.modl.build.mods

enum class ModLoader(
    val id: String,
    val displayName: String,
    private val hasCommonModule: Boolean,
    private val targetCatalogPrefix: String,
    val mixinTargets: MixinTargetCollection,
) {
    FABRIC("fabric", "Fabric", true, "fabric-api-", MixinTargetCollection.CONFIG_PLUGIN),
    NEOFORGE("neoforge", "NeoForge", true, "neoforge-", MixinTargetCollection.DECLARED_MIXINS),
    FORGE("forge", "Forge", false, "forge-", MixinTargetCollection.CONFIG_PLUGIN);

    val outerModules: List<String>
        get() = if (hasCommonModule) listOf(COMMON_MODULE) else emptyList()

    val directory: String
        get() = "$MODS_DIRECTORY/$id"

    val path: String
        get() = "$MODS_PATH:$id"

    val targetsFile: String
        get() = "$directory/$TARGETS_FILE_NAME"

    val archiveName: String
        get() = "modl-$id"

    val distributionPath: String
        get() = "$path:$DISTRIBUTION_MODULE"

    fun modulePath(module: String): String = "$path:$module"

    fun serverName(minecraft: String): String = "$name/$minecraft"

    fun targetCatalogKey(target: ModTargetSpec): String = targetCatalogPrefix + target.catalogKey

    fun targetCatalogKeys(catalog: String): Set<String> =
        Regex("(?m)^${Regex.escape(targetCatalogPrefix)}([0-9]+(?:-[0-9]+)+)\\s*=").findAll(catalog).map { it.groupValues[1] }.toSet()

    companion object {
        const val MODS_DIRECTORY = "minecraft/mods"
        const val MODS_PATH = ":minecraft:mods"
        const val TARGETS_FILE_NAME = "targets.json"
        const val SCHEMA_FILE = "$MODS_DIRECTORY/targets.schema.json"
        const val SKIP_PROPERTY = "modl.skipMods"
        const val LICENSE = "AGPL-3.0-only"
        const val ADAPTER_PROJECT_PREFIX = "v"
        const val COMMON_MODULE = "common"
        const val DISTRIBUTION_MODULE = "distribution"

        fun of(project: String): ModLoader =
            entries.firstOrNull { project.startsWith("${it.path}:") }
                ?: throw IllegalArgumentException("$project is not a mod loader project under $MODS_PATH")
    }
}
