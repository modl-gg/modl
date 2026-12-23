package gg.modl.build.fabric

import gg.modl.build.ArchiveEntries
import gg.modl.build.PluginRelocations
import gg.modl.build.mods.ModRelocations
import gg.modl.build.mods.ModdedLayout
import gg.modl.build.mods.PacketEventsSupport
import groovy.json.JsonOutput
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FabricModJarCheckTest {
    private val check = FabricModJarCheck(
        FabricModJarCheck.Expectations(
            modId = MOD_ID,
            version = VERSION,
            adapterIds = setOf(ADAPTER_1_20_1, ADAPTER_26_4),
            relocations = PluginRelocations.SHARED_CLASS_LOADER + ModRelocations.SHADED_ONLY,
        )
    )

    @Test
    fun theLayoutTheLoaderExpectsPasses() {
        assertEquals(emptyList<String>(), problems(mod()))
    }

    @Test
    fun theOuterMetadataNestsEveryAdapterAndNeedsTheAdapterCapability() {
        val depends = outerMetadata()["depends"] as Map<*, *>

        assertEquals(VERSION, depends[FabricModLayout.ADAPTER_CAPABILITY])
        assertEquals(listOf("1.20.1", "26.4"), depends[FabricModLayout.MINECRAFT_MOD])
        assertEquals(">=17", depends[FabricModLayout.JAVA_MOD])
        assertEquals("*", depends[FabricModLayout.FABRIC_API_MOD])
        assertEquals(listOf(nested(ADAPTER_1_20_1), nested(ADAPTER_26_4)), (outerMetadata()["jars"] as List<*>).map { (it as Map<*, *>)["file"] })
    }

    @Test
    fun theOuterMetadataSuggestsTheProxyForwardingModModlDetects() {
        assertEquals(mapOf(FabricModLayout.FABRIC_PROXY_LITE_MOD to "*", "voicechat" to "*", "plasmovoice" to "*"),
            outerMetadata()["suggests"])
    }

    @Test
    fun theOuterMetadataHandsSimpleVoiceChatModlsVoicePlugin() {
        val entrypoints = outerMetadata()["entrypoints"] as Map<*, *>

        assertEquals(listOf(FabricModLayout.VOICE_CHAT_ENTRYPOINT), entrypoints[FabricModLayout.VOICE_CHAT_ENTRYPOINT_KEY])
    }

    @Test
    fun aModWithoutTheVoicePluginClassIsRefused() {
        val problems = problems(mod(withVoicePlugin = false))

        assertTrue(problems.any { it.contains(FabricModLayout.VOICE_CHAT_ENTRYPOINT) }, problems.toString())
    }

    @Test
    fun anAdapterIsAnOptionalNestedModThatProvidesTheCapabilityForOneRelease() {
        val metadata = FabricModMetadata.adapter(PROJECT, FabricModMetadata.Adapter(ADAPTER_26_4, "26.4", 25, ADAPTER_CLASS, UNAVAILABLE))

        assertEquals(listOf(FabricModLayout.ADAPTER_CAPABILITY), metadata["provides"])
        assertEquals("26.4", (metadata["depends"] as Map<*, *>)[FabricModLayout.MINECRAFT_MOD])
        assertEquals(mapOf(FabricModLayout.ADAPTER_ENTRYPOINT_KEY to listOf(ADAPTER_CLASS)), metadata["entrypoints"])
        assertEquals(listOf("modl-fabric-26_4.mixins.json"), metadata["mixins"])
    }

    @Test
    fun anAdapterRecommendsPacketEventsWhereItWorksAndBreaksTheBuildsKnownToFail() {
        val supported = FabricModMetadata.adapter(PROJECT,
            FabricModMetadata.Adapter(ADAPTER_26_4, "26.4", 25, ADAPTER_CLASS, FabricModMetadata.PacketEvents(PacketEventsSupport.SUPPORTED, null)))
        val broken = FabricModMetadata.adapter(PROJECT,
            FabricModMetadata.Adapter(ADAPTER_26_4, "26.4", 25, ADAPTER_CLASS, FabricModMetadata.PacketEvents(PacketEventsSupport.BROKEN, "<=2.15.1")))
        val unavailable = FabricModMetadata.adapter(PROJECT, FabricModMetadata.Adapter(ADAPTER_1_20_1, "1.20.1", 17, ADAPTER_CLASS, UNAVAILABLE))

        assertEquals(mapOf(FabricModLayout.PACKET_EVENTS_MOD to "*"), supported["recommends"])
        assertEquals(null, supported["breaks"])
        assertEquals(mapOf(FabricModLayout.PACKET_EVENTS_MOD to "<=2.15.1"), broken["breaks"])
        assertEquals(null, broken["recommends"])
        assertEquals(null, unavailable["recommends"])
        assertEquals(null, unavailable["breaks"])
    }

    @Test
    fun anAdapterEntrypointThatDoesNotImplementTheAdapterInterfaceIsRefused() {
        val wrong = adapter(ADAPTER_26_4, "26.4", 25, entrypoint = classFile(name = ADAPTER_CLASS))

        assertContains(problems(mod(adapters = listOf(adapter(ADAPTER_1_20_1, "1.20.1", 17), wrong))), "does not implement ${FabricModLayout.ADAPTER_INTERFACE}")
    }

    @Test
    fun aClassOutsideModlInTheOuterJarIsRefused() {
        val problems = problems(mod(extra = mapOf("com/google/common/base/Strings.class" to CLASS)))

        assertContains(problems, "com/google/common/base/Strings.class is not a modl class")
    }

    @Test
    fun twoAdaptersForTheSameReleaseSpelledDifferentlyAreRefused() {
        val problems = problems(mod(adapters = listOf(adapter(ADAPTER_1_20_1, "1.21", 17), adapter(ADAPTER_26_4, "1.21.0", 25))))

        assertContains(problems, "all claim Minecraft 1.21")
    }

    @Test
    fun anOuterModWithoutTheFabricApiDependencyIsRefused() {
        val metadata = outerMetadata().toMutableMap()
        metadata["depends"] = (metadata["depends"] as Map<*, *>).toMutableMap().apply { remove(FabricModLayout.FABRIC_API_MOD) }

        assertContains(problems(mod(metadata = metadata)), "must depend on ${FabricModLayout.FABRIC_API_MOD}")
    }

    @Test
    fun aServerEntrypointThatDoesNotLookUpTheAdaptersIsRefused() {
        val problems = problems(mod(extra = mapOf(classEntry(FabricModLayout.SERVER_ENTRYPOINT) to CLASS)))

        assertContains(problems, "does not look up the ${FabricModLayout.ADAPTER_ENTRYPOINT_KEY} entrypoint")
    }

    @Test
    fun anAdapterServiceFileIsRefused() {
        val leaking = adapter(ADAPTER_26_4, "26.4", 25, extra = mapOf("META-INF/services/java.sql.Driver" to "x".toByteArray()))

        assertContains(problems(mod(adapters = listOf(adapter(ADAPTER_1_20_1, "1.20.1", 17), leaking))), "META-INF/services/java.sql.Driver")
    }

    @Test
    fun anUnrelocatedLibraryReferenceInAnAdapterIsRefused() {
        val unrelocated = adapter(ADAPTER_26_4, "26.4", 25,
            extra = mapOf("gg/modl/minecraft/fabric/Yaml.class" to classFile(references = listOf("org/yaml/snakeyaml/Yaml"))))

        assertContains(problems(mod(adapters = listOf(adapter(ADAPTER_1_20_1, "1.20.1", 17), unrelocated))), "references the unrelocated org/yaml/snakeyaml/")
    }

    @Test
    fun theCheckReportsTheNestedAdaptersInReleaseOrder() {
        assertEquals(listOf(ADAPTER_1_20_1, ADAPTER_26_4), check.check(mod()).adapters.map { it.id })
    }

    @Test
    fun twoAdaptersForOneMinecraftVersionAreRefused() {
        val problems = problems(mod(adapters = listOf(adapter(ADAPTER_1_20_1, "1.20.1", 17), adapter(ADAPTER_26_4, "1.20.1", 25))))

        assertContains(problems, "all claim Minecraft 1.20.1")
    }

    @Test
    fun anAdapterThatDoesNotProvideTheCapabilityIsRefused() {
        val problems = problems(mod(adapters = listOf(adapter(ADAPTER_1_20_1, "1.20.1", 17), adapter(ADAPTER_26_4, "26.4", 25,
            provides = emptyList()))))

        assertContains(problems, "must provide ${FabricModLayout.ADAPTER_CAPABILITY}")
    }

    @Test
    fun anAdapterWithAVersionRangeIsRefused() {
        val problems = problems(mod(adapters = listOf(adapter(ADAPTER_1_20_1, ">=1.20.1", 17), adapter(ADAPTER_26_4, "26.4", 25))))

        assertContains(problems, "one exact Minecraft release")
    }

    @Test
    fun aNestedJarMissingFromTheOuterListIsRefused() {
        val listed = outerMetadata(jars = listOf(nested(ADAPTER_1_20_1)))

        assertContains(problems(mod(metadata = listed)), "lists the nested jars")
    }

    @Test
    fun anOuterMinecraftListThatDiffersFromTheAdaptersIsRefused() {
        val metadata = outerMetadata(minecraft = listOf("1.20.1", "26.4", "1.21.5"))

        assertContains(problems(mod(metadata = metadata)), "but the adapters cover")
    }

    @Test
    fun anAdapterTheBuildDoesNotHaveIsRefused() {
        val problems = problems(mod(adapters = listOf(adapter(ADAPTER_1_20_1, "1.20.1", 17))))

        assertContains(problems, "but the build has")
    }

    @Test
    fun outerClassesThatReachMinecraftAreRefused() {
        val problems = problems(mod(extra = mapOf("gg/modl/minecraft/fabric/Leak.class" to classFile(references = listOf("net/minecraft/server/MinecraftServer")))))

        assertContains(problems, "Leak.class references net/minecraft/")
    }

    @Test
    fun anAdapterThatShadesCoreClassesIsRefused() {
        val shading = adapter(ADAPTER_26_4, "26.4", 25, extra = mapOf("gg/modl/minecraft/core/boot/PluginLifecycle.class" to CLASS))

        assertContains(problems(mod(adapters = listOf(adapter(ADAPTER_1_20_1, "1.20.1", 17), shading))), "carries only adapter classes")
    }

    private fun problems(mod: ArchiveEntries): List<String> = check.check(mod).problems

    private fun assertContains(problems: List<String>, fragment: String) {
        assertTrue(problems.any { fragment in it }, "expected a problem containing '$fragment' in $problems")
    }

    private fun adapter(
        id: String,
        minecraft: String,
        java: Int,
        provides: List<String> = listOf(FabricModLayout.ADAPTER_CAPABILITY),
        entrypoint: ByteArray = ADAPTER_ENTRYPOINT_CLASS,
        extra: Map<String, ByteArray> = emptyMap(),
    ): Pair<String, ByteArray> {
        val adapter = FabricModMetadata.Adapter(id, minecraft, java, ADAPTER_CLASS, UNAVAILABLE)
        val metadata = FabricModMetadata.adapter(PROJECT, adapter).toMutableMap()
        metadata["provides"] = provides
        val mixins = FabricModMetadata.mixinConfig(adapter, listOf("LoginGateMixin"), refmap = true)
        return "$id-$VERSION.jar" to jar(
            mapOf(
                "META-INF/MANIFEST.MF" to "Manifest-Version: 1.0\n".toByteArray(),
                FabricModLayout.MOD_METADATA to JsonOutput.toJson(metadata).toByteArray(),
                FabricModLayout.mixinConfig(id) to JsonOutput.toJson(mixins).toByteArray(),
                FabricModLayout.refmap(id) to "{}".toByteArray(),
                classEntry(ADAPTER_CLASS) to entrypoint,
                classEntry(ModdedLayout.MIXIN_TARGET_PLUGIN) to CLASS,
                "${FabricModLayout.MIXIN_PACKAGE.replace('.', '/')}/LoginGateMixin.class" to CLASS,
            ) + extra
        )
    }

    private fun outerMetadata(
        jars: List<String>? = null,
        minecraft: List<String>? = null,
    ): Map<String, Any> {
        val adapters = defaultAdapters().map { (name, bytes) -> checkNotNull(FabricAdapterJar.of(ArchiveEntries.read(name, bytes))) }
        val metadata = FabricModMetadata.outer(MOD_ID, DESCRIPTION, adapters).toMutableMap()
        if (jars != null) metadata["jars"] = jars.map { mapOf("file" to it) }
        if (minecraft != null) {
            metadata["depends"] = (metadata["depends"] as Map<*, *>).toMutableMap().apply { put(FabricModLayout.MINECRAFT_MOD, minecraft) }
        }
        return metadata
    }

    private fun defaultAdapters(): List<Pair<String, ByteArray>> =
        listOf(adapter(ADAPTER_1_20_1, "1.20.1", 17), adapter(ADAPTER_26_4, "26.4", 25))

    private fun mod(
        metadata: Map<String, Any> = outerMetadata(),
        adapters: List<Pair<String, ByteArray>> = defaultAdapters(),
        extra: Map<String, ByteArray> = emptyMap(),
        withVoicePlugin: Boolean = true,
    ): ArchiveEntries {
        val entries = linkedMapOf(
            FabricModLayout.MOD_METADATA to JsonOutput.toJson(metadata).toByteArray(),
            classEntry(FabricModLayout.SERVER_ENTRYPOINT) to classFile(references = listOf("net/fabricmc/loader/api/FabricLoader"), strings = listOf(FabricModLayout.ADAPTER_ENTRYPOINT_KEY)),
            classEntry(FabricModLayout.ADAPTER_INTERFACE) to CLASS,
            "gg/modl/libs/cirrus/common/CirrusRegistration.class" to CLASS,
        )
        if (withVoicePlugin) entries[classEntry(FabricModLayout.VOICE_CHAT_ENTRYPOINT)] = CLASS
        adapters.forEach { (name, bytes) -> entries["${FabricModLayout.NESTED_JARS_DIRECTORY}/$name"] = bytes }
        entries.putAll(extra)
        return ArchiveEntries.read("$MOD_ID-$VERSION.jar", jar(entries))
    }

    private fun jar(entries: Map<String, ByteArray>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun nested(id: String): String = "${FabricModLayout.NESTED_JARS_DIRECTORY}/$id-$VERSION.jar"

    private fun classEntry(binaryName: String): String = binaryName.replace('.', '/') + ".class"

    private companion object {
        const val MOD_ID = "modl"
        const val VERSION = "3.0.0"
        const val ADAPTER_1_20_1 = "modl-fabric-1_20_1"
        const val ADAPTER_26_4 = "modl-fabric-26_4"
        val PROJECT = FabricModMetadata.Project("modl", VERSION, "tigerbong, byteful", "https://example.invalid", "0.20.1")
        val DESCRIPTION = FabricModMetadata.Description(PROJECT, "moderation")
        const val ADAPTER_CLASS = "gg.modl.minecraft.fabric.ModlFabricAdapter"
        val UNAVAILABLE = FabricModMetadata.PacketEvents(PacketEventsSupport.UNAVAILABLE, null)
        val CLASS = classFile()
        val ADAPTER_ENTRYPOINT_CLASS = classFile(name = ADAPTER_CLASS, interfaces = listOf(FabricModLayout.ADAPTER_INTERFACE))

        fun classFile(
            references: List<String> = emptyList(),
            strings: List<String> = emptyList(),
            name: String = "gg.modl.minecraft.fabric.Example",
            interfaces: List<String> = emptyList(),
        ): ByteArray {
            val writer = ClassWriter(0)
            writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, FabricModLayout.internalName(name), null, "java/lang/Object",
                interfaces.map(FabricModLayout::internalName).toTypedArray())
            references.forEachIndexed { index, type -> writer.visitField(Opcodes.ACC_PRIVATE, "field$index", "L$type;", null, null).visitEnd() }
            val method = writer.visitMethod(Opcodes.ACC_STATIC, "constants", "()V", null, null)
            method.visitCode()
            strings.forEach {
                method.visitLdcInsn(it)
                method.visitInsn(Opcodes.POP)
            }
            method.visitInsn(Opcodes.RETURN)
            method.visitMaxs(1, 0)
            method.visitEnd()
            writer.visitEnd()
            return writer.toByteArray()
        }
    }
}
