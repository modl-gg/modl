package gg.modl.build

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DistributionJarCheckTest {
    private val pin = EmbeddedPayloadPin(VERSION, "5".repeat(64), 1234)
    private val proto = archive(PROTO_JAR, mapOf(PROTO_CLASS to classFile(), BUF_VALIDATE_CLASS to classFile()), setOf(VendoredComponent.PROTOVALIDATE))
    private val core = module(":minecraft:core", ModuleHost.ANY, CORE_ENTRIES + ("module-info.class" to classFile()), CORE_VENDORED)
    private val spigot = module(":minecraft:platforms:spigot", ModuleHost.SPIGOT, SPIGOT_ENTRIES)

    @Test
    fun aJarThatPacksExactlyItsModulesPasses() {
        assertEquals(emptyList<String>(), problems(jar()))
    }

    @Test
    fun aModuleOfAHostTheJarDoesNotServeIsRefused() {
        val fabric = module(":minecraft:platforms:fabric:common", ModuleHost.FABRIC, mapOf(FABRIC_CLASS to classFile()))

        assertContains(problems(jar(extra = mapOf(FABRIC_CLASS to classFile())), modules = listOf(core, spigot, fabric)),
            ":minecraft:platforms:fabric:common is a FABRIC module")
    }

    @Test
    fun aBungeeChatModuleShipsInAJarThatServesSpigot() {
        val chat = module(":minecraft:platforms:bungee-chat", ModuleHost.BUNGEE_CHAT, mapOf(BUNGEE_CHAT_CLASS to classFile()))

        assertEquals(emptyList<String>(), problems(jar(extra = mapOf(BUNGEE_CHAT_CLASS to classFile())), modules = listOf(core, spigot, chat)))
    }

    @Test
    fun theEmbeddedServerModuleIsRefused() {
        val server = module(":backend", ModuleHost.SERVER, mapOf(SERVER_CLASS to classFile()))

        assertContains(problems(jar(extra = mapOf(SERVER_CLASS to classFile())), modules = listOf(core, spigot, server)),
            ":backend is a SERVER module")
    }

    @Test
    fun anExternalLibraryIsRefused() {
        val gson = module("com.google.code.gson:gson:2.13.2", null, mapOf("com/google/gson/Gson.class" to classFile()))

        assertContains(problems(jar(), modules = listOf(core, spigot, gson)), "com.google.code.gson:gson:2.13.2 is not a modl module")
    }

    @Test
    fun aDeclaredShadedLibraryShipsRelocatedWithItsLicenseText() {
        val snakeyaml = module("org.yaml:snakeyaml:2.7", null, mapOf("org/yaml/snakeyaml/Yaml.class" to classFile()))
        val relocated = "gg/modl/libs/snakeyaml/Yaml.class"
        val license = "${LegalNotices.JAR_LICENSE_TEXTS}/${ShadedLibrary.SNAKEYAML.license}"
        val modules = listOf(core, spigot, snakeyaml)
        val shaded = listOf(PluginRelocations.SNAKEYAML)

        assertEquals(emptyList<String>(), problems(jar(extra = mapOf(relocated to classFile(), license to TEXT)), modules, shaded,
            shadedLibraries = setOf(ShadedLibrary.SNAKEYAML)))
        assertContains(problems(jar(extra = mapOf(relocated to classFile())), modules, shaded, shadedLibraries = setOf(ShadedLibrary.SNAKEYAML)),
            "missing the license text $license of the packed ${ShadedLibrary.SNAKEYAML.module}")
        assertContains(problems(jar(extra = mapOf(relocated to classFile(), license to TEXT)), modules, shaded),
            "org.yaml:snakeyaml:2.7 is not a modl module")
    }

    @Test
    fun aShadedLibraryThatPacksClassesOutsideItsRelocationIsRefused() {
        val snakeyaml = module("org.yaml:snakeyaml:2.7", null,
            mapOf("org/yaml/snakeyaml/Yaml.class" to classFile(), "com/google/errorprone/Annotation.class" to classFile()))

        assertContains(problems(jar(), listOf(core, spigot, snakeyaml), listOf(PluginRelocations.SNAKEYAML), shadedLibraries = setOf(ShadedLibrary.SNAKEYAML)),
            "org.yaml:snakeyaml:2.7 packs com/google/errorprone/, outside the relocated org.yaml.snakeyaml")
    }

    @Test
    fun anEntryOfAPackedModuleThatDoesNotShipIsRefused() {
        assertContains(problems(jar(without = setOf(LIFECYCLE_CLASS))), "missing $LIFECYCLE_CLASS of :minecraft:core")
    }

    @Test
    fun anEntryFromNoPackedModuleIsRefused() {
        assertContains(problems(jar(extra = mapOf(SERVER_CLASS to classFile()))), "$SERVER_CLASS comes from no module this jar packs")
    }

    @Test
    fun excludedModuleEntriesAndTheirManifestsAreNotExpected() {
        val problems = problems(jar())

        assertTrue(problems.none { "module-info.class" in it || PluginJarContents.MANIFEST in it }, problems.toString())
    }

    @Test
    fun shadedModuleEntriesAreExpectedAtTheirRelocatedPath() {
        val cirrus = module(":libs:cirrus:cirrus-common", ModuleHost.ANY, mapOf(CIRRUS_CLASS to classFile()), setOf(VendoredComponent.CIRRUS))
        val relocated = "gg/modl/libs/cirrus/common/Menu.class"
        val cirrusLicense = "${LegalNotices.JAR_LICENSE_TEXTS}/${VendoredComponent.CIRRUS.license}"

        assertEquals(emptyList<String>(), problems(jar(extra = mapOf(relocated to classFile(), cirrusLicense to TEXT)),
            modules = listOf(core, spigot, cirrus), shaded = listOf(CIRRUS_RELOCATION)))
        assertContains(problems(jar(extra = mapOf(CIRRUS_CLASS to classFile(), cirrusLicense to TEXT)),
            modules = listOf(core, spigot, cirrus), shaded = listOf(CIRRUS_RELOCATION)), "missing $relocated")
    }

    @Test
    fun theDescriptorOfAServedHostIsRequired() {
        assertContains(problems(jar(without = setOf(ModuleHost.SPIGOT.requiredDescriptor())), modules = listOf(core)),
            "missing the SPIGOT descriptor plugin.yml")
    }

    @Test
    fun theDescriptorOfAnotherHostIsRefused() {
        assertContains(problems(jar(extra = mapOf(ModuleHost.FABRIC.requiredDescriptor() to TEXT))), "fabric.mod.json belongs to FABRIC")
    }

    @Test
    fun retiredBridgePackagesAreRefused() {
        val bridge = "gg/modl/minecraft/core/bridge/BridgeClient.class"
        val withBridge = module(":minecraft:core", ModuleHost.ANY, CORE_ENTRIES + (bridge to classFile()), CORE_VENDORED)

        assertContains(problems(jar(extra = mapOf(bridge to classFile())), modules = listOf(withBridge, spigot)),
            "removed TCP bridge protocol (gg/modl/minecraft/core/bridge/) must not ship")
    }

    @Test
    fun aBundledLibraryOtherThanThePinnedOneIsRefused() {
        val other = archive(PROTO_JAR, mapOf(PROTO_CLASS to classFile(), "gg/modl/proto/Other.class" to classFile()), emptySet())

        assertContains(problems(jar(bundled = other)), "is not the library pinned for loading at runtime")
        assertContains(problems(jar(extra = mapOf("${PluginJarContents.BUNDLED_LIBRARIES_DIRECTORY}/gson.jar" to TEXT))),
            "modl-libs/gson.jar is not a library loaded at runtime")
    }

    @Test
    fun classesOfABundledLibraryMustNotShipAsClasses() {
        val shaded = module(":proto", ModuleHost.ANY, mapOf(PROTO_CLASS to classFile()))

        assertContains(problems(jar(extra = mapOf(PROTO_CLASS to classFile())), modules = listOf(core, spigot, shaded)),
            "gg/modl/proto/modl/v1/ belongs to a library bundled in modl-libs/")
    }

    @Test
    fun aPayloadPinForAnotherArchiveIsRefused() {
        val other = EmbeddedPayloadPin(VERSION, "6".repeat(64), 1234)

        assertContains(problems(jar(pinned = other)), "payload.txt pins")
    }

    @Test
    fun theEmbeddedServerMustNotShipInsideTheJar() {
        val stray = "${PluginJarContents.EMBEDDED_PAYLOAD_DIRECTORY}/modl-embedded-$VERSION.zip"

        assertContains(problems(jar(extra = mapOf(stray to TEXT))), "$stray must not ship")
    }

    @Test
    fun aClassThatReferencesAnUnrelocatedLibraryIsRefused() {
        val leak = "gg/modl/minecraft/core/Leak.class"
        val leaking = module(":minecraft:core", ModuleHost.ANY, CORE_ENTRIES + (leak to classFile(references = listOf("com/google/gson/Gson"))), CORE_VENDORED)

        assertContains(problems(jar(extra = mapOf(leak to classFile(references = listOf("com/google/gson/Gson")))),
            modules = listOf(leaking, spigot)), "$leak references the unrelocated com/google/gson/")
    }

    @Test
    fun runtimeLoadedLibrariesMustNotShip() {
        assertContains(problems(jar(extra = mapOf("gg/modl/libs/gson/Gson.class" to classFile()))), "the jar ships gg/modl/libs/gson/")
    }

    @Test
    fun packedVendoredCodeNeedsItsLicenseText() {
        val license = "${LegalNotices.JAR_LICENSE_TEXTS}/${VendoredComponent.SIGNED_VELOCITY.license}"

        assertContains(problems(jar(without = setOf(license))), "missing the license text $license")
    }

    @Test
    fun vendoredCodeInABundledLibraryNeedsItsLicenseText() {
        val license = "${LegalNotices.JAR_LICENSE_TEXTS}/${VendoredComponent.PROTOVALIDATE.license}"

        assertContains(problems(jar(without = setOf(license))), "missing the license text $license")
    }

    @Test
    fun packedThirdPartyDataNeedsItsLicenseText() {
        val license = "${LegalNotices.JAR_LICENSE_TEXTS}/${ThirdPartyData.UNICODE_DATA.license}"
        val rules = DistributionJarCheck.Module(":libs:chat-rules", ModuleHost.ANY, emptySet(),
            ArchiveEntries.read("chat-rules.jar", zip(mapOf(CHAT_RULES_DATA to TEXT))), setOf(ThirdPartyData.UNICODE_DATA))

        assertContains(problems(jar(extra = mapOf(CHAT_RULES_DATA to TEXT)), modules = listOf(core, spigot, rules)),
            "missing the license text $license of the packed data of :libs:chat-rules")
        assertEquals(emptyList<String>(), problems(jar(extra = mapOf(CHAT_RULES_DATA to TEXT, license to TEXT)), modules = listOf(core, spigot, rules)))
    }

    @Test
    fun vendoredCodeThatIsNotPackedNeedsNoLicenseText() {
        val problems = problems(jar())

        assertTrue(problems.none { VendoredComponent.CIRRUS.license in it }, problems.toString())
    }

    @Test
    fun vendoredCodeItsModuleDoesNotDeclareIsRefused() {
        val undeclared = module(":minecraft:core", ModuleHost.ANY, CORE_ENTRIES)

        assertContains(problems(jar(), modules = listOf(undeclared, spigot)),
            ":minecraft:core packs io/github/_4drian3d/signedvelocity/shared/, which is neither modl code nor vendored code it declares")
    }

    @Test
    fun vendoredCodeABundledLibraryDoesNotDeclareIsRefused() {
        assertContains(problems(jar(), bundled = proto.declaring(emptySet())),
            ":proto packs com/buf/validate/, which is neither modl code nor vendored code it declares")
    }

    @Test
    fun aDeclaredComponentNeedsItsLicenseTextWhereverItIsPacked() {
        val license = "${LegalNotices.JAR_LICENSE_TEXTS}/${VendoredComponent.LIBBY.license}"
        val libby = module(":libs:libby:libby-core", ModuleHost.ANY, mapOf(LIBBY_CLASS to classFile()), setOf(VendoredComponent.LIBBY))

        assertContains(problems(jar(extra = mapOf(LIBBY_CLASS to classFile())), modules = listOf(core, spigot, libby)),
            "missing the license text $license")
        assertEquals(emptyList<String>(), problems(jar(extra = mapOf(LIBBY_CLASS to classFile(), license to TEXT)),
            modules = listOf(core, spigot, libby)))
    }

    @Test
    fun theReleaseKeysAndNoticesAreRequired() {
        val noKeys = module(":minecraft:core", ModuleHost.ANY, CORE_ENTRIES - PluginJarContents.RELEASE_KEYS, CORE_VENDORED)

        assertContains(problems(jar(without = setOf(PluginJarContents.RELEASE_KEYS)), modules = listOf(noKeys, spigot)),
            "missing ${PluginJarContents.RELEASE_KEYS}")
        assertContains(problems(jar(without = setOf("LICENSE"))), "missing LICENSE")
    }

    @Test
    fun theJarsOwnEntriesAreExplainedByTheCaller() {
        val nested = "META-INF/jars/adapter.jar"

        assertEquals(emptyList<String>(), check().check(jar(extra = mapOf(nested to TEXT))) { it == nested })
    }

    private fun check(
        modules: List<DistributionJarCheck.Module> = listOf(core, spigot),
        shaded: List<PackageRelocation> = emptyList(),
        bundled: Bundle = proto,
        shadedLibraries: Set<ShadedLibrary> = emptySet(),
    ) = DistributionJarCheck(
        DistributionJarCheck.Expectations(
            hosts = setOf(ModuleHost.SPIGOT),
            modules = modules,
            bundledLibraries = listOf(DistributionJarCheck.BundledLibrary(":proto", bundled.vendored, bundled.sha256, bundled.entries)),
            payload = pin,
            runtimeLoaded = PluginRelocations.ALL,
            shaded = shaded,
            shadedLibraries = shadedLibraries,
        )
    )

    private fun problems(
        jar: ArchiveEntries,
        modules: List<DistributionJarCheck.Module> = listOf(core, spigot),
        shaded: List<PackageRelocation> = emptyList(),
        bundled: Bundle = proto,
        shadedLibraries: Set<ShadedLibrary> = emptySet(),
    ): List<String> = check(modules, shaded, bundled, shadedLibraries).check(jar) { false }

    private fun assertContains(problems: List<String>, fragment: String) {
        assertTrue(problems.any { fragment in it }, "expected a problem containing '$fragment' in $problems")
    }

    private fun jar(
        extra: Map<String, ByteArray> = emptyMap(),
        without: Set<String> = emptySet(),
        pinned: EmbeddedPayloadPin = pin,
        bundled: Bundle = proto,
    ): ArchiveEntries {
        val entries = linkedMapOf(
            PluginJarContents.MANIFEST to TEXT,
            "LICENSE" to TEXT,
            "THIRD_PARTY_NOTICES.md" to TEXT,
            "${LegalNotices.JAR_LICENSE_TEXTS}/${VendoredComponent.SIGNED_VELOCITY.license}" to TEXT,
            "${LegalNotices.JAR_LICENSE_TEXTS}/${VendoredComponent.PROTOVALIDATE.license}" to TEXT,
            PluginJarContents.EMBEDDED_PAYLOAD_PIN to pinned.write().toByteArray(),
            "${PluginJarContents.BUNDLED_LIBRARIES_DIRECTORY}/$PROTO_JAR" to bundled.bytes,
        )
        entries.putAll(CORE_ENTRIES.filterKeys { it != PluginJarContents.MANIFEST })
        entries.putAll(SPIGOT_ENTRIES)
        entries.putAll(extra)
        return ArchiveEntries.read("modl-$VERSION.jar", zip(entries.filterKeys { it !in without }))
    }

    private fun module(
        component: String,
        host: ModuleHost?,
        entries: Map<String, ByteArray>,
        vendored: Set<VendoredComponent> = emptySet(),
    ) = DistributionJarCheck.Module(component, host, vendored, ArchiveEntries.read("${component.substringAfterLast(':')}.jar", zip(entries)))

    private fun archive(name: String, entries: Map<String, ByteArray>, vendored: Set<VendoredComponent>): Bundle =
        Bundle(name, zip(entries), vendored)

    private class Bundle(private val name: String, val bytes: ByteArray, val vendored: Set<VendoredComponent>) {
        val entries: ArchiveEntries = ArchiveEntries.read(name, bytes)
        val sha256: String = bytes.inputStream().use { it.sha256().toHex() }

        fun declaring(components: Set<VendoredComponent>): Bundle = Bundle(name, bytes, components)
    }

    private companion object {
        const val VERSION = "3.0.0"
        const val PROTO_JAR = "proto-3.0.0.jar"
        const val PROTO_CLASS = "gg/modl/proto/modl/v1/Player.class"
        const val BUF_VALIDATE_CLASS = "com/buf/validate/Validate.class"
        const val LIFECYCLE_CLASS = "gg/modl/minecraft/core/boot/PluginLifecycle.class"
        const val SERVER_CLASS = "gg/modl/backend/BackendApplication.class"
        const val FABRIC_CLASS = "gg/modl/minecraft/fabric/FabricMod.class"
        const val BUNGEE_CHAT_CLASS = "gg/modl/minecraft/bungeechat/ChatComponents.class"
        const val CIRRUS_CLASS = "dev/simplix/cirrus/common/Menu.class"
        const val LIBBY_CLASS = "com/alessiodp/libby/LibraryManager.class"
        const val CHAT_RULES_DATA = "gg/modl/chat/text/unicode-tables.bin"
        val CORE_VENDORED = setOf(VendoredComponent.SIGNED_VELOCITY)
        val TEXT = "text".toByteArray()
        val CIRRUS_RELOCATION = PackageRelocation(VendoredComponent.CIRRUS.packageName, "gg.modl.libs.cirrus", providedBy = "TEST")

        val CORE_ENTRIES: Map<String, ByteArray> = mapOf(
            PluginJarContents.MANIFEST to TEXT,
            LIFECYCLE_CLASS to classFile(),
            "io/github/_4drian3d/signedvelocity/shared/SignedConstants.class" to classFile(),
            PluginJarContents.RELEASE_KEYS to TEXT,
            "config.yml" to TEXT,
        )

        val SPIGOT_ENTRIES: Map<String, ByteArray> = mapOf(
            ModuleHost.SPIGOT.requiredDescriptor() to "name: modl\nsoftdepend: [packetevents]\n".toByteArray(),
            "gg/modl/minecraft/spigot/SpigotPlugin.class" to classFile(),
        )

        fun zip(entries: Map<String, ByteArray>): ByteArray {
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

        fun classFile(references: List<String> = emptyList()): ByteArray {
            val writer = ClassWriter(0)
            writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "gg/modl/Example", null, "java/lang/Object", null)
            references.forEachIndexed { index, type -> writer.visitField(Opcodes.ACC_PRIVATE, "field$index", "L$type;", null, null).visitEnd() }
            writer.visitEnd()
            return writer.toByteArray()
        }
    }
}
