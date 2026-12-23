package gg.modl.build.fabric

import gg.modl.build.ArchiveEntries
import gg.modl.build.ModlPackages
import gg.modl.build.PackageRelocation
import gg.modl.build.PluginJarContents
import gg.modl.build.linkage.ClassFile
import gg.modl.build.mods.ModdedLayout

class FabricModJarCheck(private val expected: Expectations) {
    data class Expectations(
        val modId: String,
        val version: String,
        val adapterIds: Set<String>,
        val relocations: List<PackageRelocation>,
    )

    class Result(val problems: List<String>, val adapters: List<FabricAdapterJar>)

    private val unrelocatedPackages = expected.relocations.map { pathOf(it.pattern) }
    private val relocatedPackages = expected.relocations.map { pathOf(it.destination) }

    fun check(mod: ArchiveEntries): Result {
        val metadata = mod.json(FabricModLayout.MOD_METADATA)
            ?: return Result(listOf("missing or unreadable ${FabricModLayout.MOD_METADATA}"), emptyList())
        val problems = mutableListOf<String>()
        val nested = nestedAdapters(mod, problems)
        val adapters = nested.mapNotNull { it.second }
        problems += outerMetadataProblems(metadata, mod, nested)
        val outerClasses = parsedClasses(OUTER_LABEL, mod, problems)
        problems += outerContentProblems(mod, outerClasses)
        nested.forEach { (archive, adapter) -> problems += adapterProblems(archive, adapter, mod) }
        problems += overlapProblems(adapters)
        val ids = adapters.map { it.id }.toSet()
        if (ids != expected.adapterIds) {
            problems += "the nested adapters are ${ids.sorted()}, but the build has ${expected.adapterIds.sorted()}"
        }
        return Result(problems, adapters.sortedWith(FabricAdapterJar.RELEASE_ORDER))
    }

    private fun relocationProblems(label: String, archive: ArchiveEntries, classes: Map<String, ClassFile>): List<String> {
        val problems = mutableListOf<String>()
        (unrelocatedPackages + relocatedPackages).forEach { prefix ->
            if (archive.names.any { it.startsWith(prefix) }) problems += "$label ships $prefix; only the outer jar carries relocated libraries"
        }
        classes.forEach { (entry, parsed) ->
            unrelocatedPackages.filter { prefix -> parsed.referencedClasses.any { it.startsWith(prefix) } }
                .forEach { problems += "$label: $entry references the unrelocated $it" }
        }
        return problems
    }

    private fun nestedAdapters(mod: ArchiveEntries, problems: MutableList<String>): List<Pair<ArchiveEntries, FabricAdapterJar?>> =
        mod.files.filter { it.startsWith(NESTED_PREFIX) }.sorted().mapNotNull { entry ->
            if (!entry.endsWith(JAR_SUFFIX) || entry.removePrefix(NESTED_PREFIX).contains('/')) {
                problems += "$entry is not a jar directly in ${FabricModLayout.NESTED_JARS_DIRECTORY}"
                return@mapNotNull null
            }
            val bytes = mod.bytes(entry) ?: return@mapNotNull null
            val archive = runCatching { ArchiveEntries.read(entry.removePrefix(NESTED_PREFIX), bytes) }.getOrElse {
                problems += "$entry is not a readable jar"
                return@mapNotNull null
            }
            archive to FabricAdapterJar.of(archive)
        }

    private fun outerMetadataProblems(
        metadata: Map<*, *>,
        mod: ArchiveEntries,
        nested: List<Pair<ArchiveEntries, FabricAdapterJar?>>,
    ): List<String> {
        val problems = mutableListOf<String>()
        val label = FabricModLayout.MOD_METADATA
        if (metadata["id"] != expected.modId) problems += "$label must have the id ${expected.modId}"
        if (metadata["version"] != expected.version) problems += "$label version is not ${expected.version}"
        if (metadata["environment"] != "server") problems += "$label must declare environment server"
        if ("mixins" in metadata) problems += "$label must not list mixins; each Minecraft adapter carries its own"
        if ("provides" in metadata) problems += "$label must not provide anything; the adapters provide ${FabricModLayout.ADAPTER_CAPABILITY}"
        val entrypoints = metadata["entrypoints"] as? Map<*, *> ?: emptyMap<Any, Any>()
        if (entrypoints.keys != setOf(SERVER_KEY, FabricModLayout.VOICE_CHAT_ENTRYPOINT_KEY) ||
            entrypoints[SERVER_KEY] != listOf(FabricModLayout.SERVER_ENTRYPOINT) ||
            entrypoints[FabricModLayout.VOICE_CHAT_ENTRYPOINT_KEY] != listOf(FabricModLayout.VOICE_CHAT_ENTRYPOINT)
        ) {
            problems += "$label must name ${FabricModLayout.SERVER_ENTRYPOINT} as its server entrypoint and " +
                "${FabricModLayout.VOICE_CHAT_ENTRYPOINT} as its ${FabricModLayout.VOICE_CHAT_ENTRYPOINT_KEY} entrypoint, and nothing else"
        }
        if (mod.bytes(classEntry(FabricModLayout.VOICE_CHAT_ENTRYPOINT)) == null) {
            problems += "the ${FabricModLayout.VOICE_CHAT_ENTRYPOINT_KEY} entrypoint ${FabricModLayout.VOICE_CHAT_ENTRYPOINT} is not in the jar"
        }
        val serverEntrypoint = mod.bytes(classEntry(FabricModLayout.SERVER_ENTRYPOINT))?.let { runCatching { ClassFile.parse(it) }.getOrNull() }
        if (serverEntrypoint == null) {
            problems += "the server entrypoint ${FabricModLayout.SERVER_ENTRYPOINT} is not a readable class in the jar"
        } else if (FabricModLayout.ADAPTER_ENTRYPOINT_KEY !in serverEntrypoint.stringConstants) {
            problems += "${FabricModLayout.SERVER_ENTRYPOINT} does not look up the ${FabricModLayout.ADAPTER_ENTRYPOINT_KEY} entrypoint the adapters declare"
        }

        val listed = (metadata["jars"] as? List<*>).orEmpty().map { (it as? Map<*, *>)?.get("file") }
        val present = nested.map { NESTED_PREFIX + it.first.name }
        if (listed.toSet() != present.toSet() || listed.size != present.size) {
            problems += "$label lists the nested jars $listed, but the jar holds $present"
        }

        val adapters = nested.mapNotNull { it.second }
        val depends = metadata["depends"] as? Map<*, *> ?: emptyMap<Any, Any>()
        if (depends[FabricModLayout.ADAPTER_CAPABILITY] != expected.version) {
            problems += "$label must depend on ${FabricModLayout.ADAPTER_CAPABILITY} ${expected.version}"
        }
        if (depends[FabricModLayout.LOADER_MOD] !is String) problems += "$label must depend on a Fabric Loader version"
        if (FabricModLayout.FABRIC_API_MOD !in depends) {
            problems += "$label must depend on ${FabricModLayout.FABRIC_API_MOD}, so Fabric Loader names it when it is missing"
        }
        val minecraft = (depends[FabricModLayout.MINECRAFT_MOD] as? List<*>).orEmpty()
        if (minecraft.toSet() != adapters.map { it.minecraft }.toSet() || minecraft.size != adapters.size) {
            problems += "$label supports Minecraft $minecraft, but the adapters cover ${adapters.map { it.minecraft }}"
        }
        val lowestJava = adapters.minOfOrNull { it.java }
        if (lowestJava != null && depends[FabricModLayout.JAVA_MOD] != ">=$lowestJava") {
            problems += "$label must require Java $lowestJava, the lowest floor of its adapters"
        }
        if (FabricModLayout.PACKET_EVENTS_MOD in depends) {
            problems += "$label must not hard-depend on PacketEvents; modl offers text menus without it"
        }
        return problems
    }

    private fun outerContentProblems(mod: ArchiveEntries, classes: Map<String, ClassFile>): List<String> {
        val problems = mutableListOf<String>()
        val classNames = mod.classes().keys
        classNames.filter { it.startsWith(MIXIN_PATH) }.forEach { problems += "$it is a mixin; only the Minecraft adapters carry mixins" }
        classes.forEach { (entry, parsed) ->
            GAME_PACKAGES.filter { prefix -> parsed.referencedClasses.any { it.startsWith(prefix) } }
                .forEach { problems += "$entry references $it; only the Minecraft adapters may" }
        }
        classNames.filterNot { it.startsWith(MODL_PATH) }
            .forEach { problems += "$it is not a modl class; the Fabric mod ships only modl's own and relocated classes, the server and other mods provide the rest" }
        return problems
    }

    private fun adapterProblems(archive: ArchiveEntries, adapter: FabricAdapterJar?, mod: ArchiveEntries): List<String> {
        val label = "${FabricModLayout.NESTED_JARS_DIRECTORY}/${archive.name}"
        if (adapter == null) return listOf("$label has no ${FabricModLayout.MOD_METADATA} naming its id, Minecraft version, and Java floor")
        val problems = mutableListOf<String>()
        val metadata = archive.json(FabricModLayout.MOD_METADATA) ?: emptyMap<Any, Any>()
        if (!ADAPTER_ID.matches(adapter.id)) problems += "$label has the id ${adapter.id}, not ${FabricModLayout.ADAPTER_ID_PREFIX}<version>"
        if (metadata["version"] != expected.version) problems += "$label version is not ${expected.version}"
        if (metadata["environment"] != "server") problems += "$label must declare environment server"
        if (metadata["provides"] != listOf(FabricModLayout.ADAPTER_CAPABILITY)) {
            problems += "$label must provide ${FabricModLayout.ADAPTER_CAPABILITY}"
        }
        if (!EXACT_RELEASE.matches(adapter.minecraft)) problems += "$label must depend on one exact Minecraft release, not ${adapter.minecraft}"
        if ("jars" in metadata) problems += "$label must not nest jars"
        val depends = metadata["depends"] as? Map<*, *> ?: emptyMap<Any, Any>()
        if (FabricModLayout.FABRIC_API_MOD !in depends) problems += "$label must depend on ${FabricModLayout.FABRIC_API_MOD}"
        if (FabricModLayout.PACKET_EVENTS_MOD in depends) {
            problems += "$label must not hard-depend on PacketEvents; modl offers text menus without it"
        }
        problems += entrypointProblems(label, archive, metadata)
        problems += mixinProblems(label, archive, adapter, metadata)
        archive.files.filterNot { allowedInAdapter(it, adapter.id) }
            .forEach { problems += "$label holds $it; an adapter carries only adapter classes and its mixin configuration" }
        archive.classes().keys.filter(mod::has).forEach { problems += "$label repeats $it from the outer jar" }
        problems += relocationProblems(label, archive, parsedClasses(label, archive, problems))
        return problems
    }

    private fun entrypointProblems(label: String, archive: ArchiveEntries, metadata: Map<*, *>): List<String> {
        val entrypoints = metadata["entrypoints"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val declared = (entrypoints[FabricModLayout.ADAPTER_ENTRYPOINT_KEY] as? List<*>).orEmpty()
        val entrypoint = declared.singleOrNull() as? String
        if (entrypoints.keys != setOf(FabricModLayout.ADAPTER_ENTRYPOINT_KEY) || entrypoint == null) {
            return listOf("$label must name one class as its only ${FabricModLayout.ADAPTER_ENTRYPOINT_KEY} entrypoint")
        }
        val parsed = archive.bytes(classEntry(entrypoint))?.let { runCatching { ClassFile.parse(it) }.getOrNull() }
            ?: return listOf("$label lacks its ${FabricModLayout.ADAPTER_ENTRYPOINT_KEY} entrypoint $entrypoint")
        return if (ADAPTER_INTERFACE_NAME in parsed.interfaces) emptyList()
        else listOf("$label entrypoint $entrypoint does not implement ${FabricModLayout.ADAPTER_INTERFACE}")
    }

    private fun mixinProblems(label: String, archive: ArchiveEntries, adapter: FabricAdapterJar, metadata: Map<*, *>): List<String> {
        val config = FabricModLayout.mixinConfig(adapter.id)
        if (metadata["mixins"] != listOf(config)) return listOf("$label must list its own mixin configuration $config")
        val mixins = archive.json(config) ?: return listOf("$label lacks $config")
        val problems = mutableListOf<String>()
        if (mixins["package"] != FabricModLayout.MIXIN_PACKAGE) problems += "$label $config must use package ${FabricModLayout.MIXIN_PACKAGE}"
        if (mixins["compatibilityLevel"] != "JAVA_${adapter.java}") problems += "$label $config must target JAVA_${adapter.java}"
        if (mixins["plugin"] != ModdedLayout.MIXIN_TARGET_PLUGIN || !archive.has(classEntry(ModdedLayout.MIXIN_TARGET_PLUGIN))) {
            problems += "$label $config must name the mixin plugin ${ModdedLayout.MIXIN_TARGET_PLUGIN}, which the adapter carries"
        }
        val classes = (mixins["server"] as? List<*>).orEmpty()
        if (classes.isEmpty()) problems += "$label $config lists no server mixins"
        classes.filterIsInstance<String>().map { classEntry("${FabricModLayout.MIXIN_PACKAGE}.$it") }
            .filterNot(archive::has)
            .forEach { problems += "$label $config lists $it, which is not in the adapter" }
        val refmap = mixins["refmap"]
        if (refmap != null && (refmap != FabricModLayout.refmap(adapter.id) || !archive.has(refmap.toString()))) {
            problems += "$label $config names the refmap $refmap, but the adapter must carry ${FabricModLayout.refmap(adapter.id)}"
        }
        return problems
    }

    private fun overlapProblems(adapters: List<FabricAdapterJar>): List<String> =
        adapters.groupBy { releaseOf(it.minecraft) }.filterValues { it.size > 1 }.map { (minecraft, claiming) ->
            "the adapters ${claiming.map { it.id }.sorted()} all claim Minecraft $minecraft"
        } + adapters.groupBy { it.id }.filterValues { it.size > 1 }.keys.map { "two nested adapters share the id $it" }

    private fun parsedClasses(label: String, archive: ArchiveEntries, problems: MutableList<String>): Map<String, ClassFile> =
        archive.classes().mapNotNull { (entry, bytes) ->
            runCatching { entry to ClassFile.parse(bytes) }.getOrElse {
                problems += "$label: $entry is not a readable class"
                null
            }
        }.toMap()

    private fun releaseOf(minecraft: String): String = minecraft.replace(TRAILING_ZEROS, "")

    private fun pathOf(packageName: String): String = packageName.replace('.', '/') + "/"

    private fun allowedInAdapter(entry: String, adapterId: String): Boolean =
        ADAPTER_CLASSES.any(entry::startsWith) || entry == PluginJarContents.MANIFEST || entry == FabricModLayout.MOD_METADATA ||
            entry == FabricModLayout.mixinConfig(adapterId) || entry == FabricModLayout.refmap(adapterId)

    private fun classEntry(binaryName: String): String = binaryName.replace('.', '/') + ".class"

    companion object {
        private const val SERVER_KEY = "server"
        private const val JAR_SUFFIX = ".jar"
        private const val OUTER_LABEL = "the outer jar"
        private val TRAILING_ZEROS = Regex("(\\.0)+$")
        private val ADAPTER_INTERFACE_NAME = FabricModLayout.internalName(FabricModLayout.ADAPTER_INTERFACE)
        private val ADAPTER_CLASSES = listOf(
            ADAPTER_INTERFACE_NAME.substringBeforeLast('/') + "/",
            FabricModLayout.internalName(ModdedLayout.ADAPTER_PACKAGE) + "/",
        )
        private val MODL_PATH = FabricModLayout.internalName(ModlPackages.ROOT) + "/"
        private val NESTED_PREFIX = "${FabricModLayout.NESTED_JARS_DIRECTORY}/"
        private val MIXIN_PATH = FabricModLayout.MIXIN_PACKAGE.replace('.', '/') + "/"
        private val ADAPTER_ID = Regex(Regex.escape(FabricModLayout.ADAPTER_ID_PREFIX) + "[0-9]+(_[0-9]+)+")
        private val EXACT_RELEASE = Regex("[0-9]+(\\.[0-9]+)+")
        private val GAME_PACKAGES = listOf("net/minecraft/", "net/fabricmc/fabric/", "org/spongepowered/")

        fun isNestedJar(entry: String): Boolean = entry.startsWith(NESTED_PREFIX)
    }
}
