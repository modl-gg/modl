package gg.modl.build.fabric

import gg.modl.build.EmbeddedPayloadPin
import gg.modl.build.sha256
import gg.modl.build.toHex
import groovy.json.JsonSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.util.zip.ZipFile

@CacheableTask
abstract class VerifyFabricMod : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val modJar: RegularFileProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val payload: ConfigurableFileCollection

    @get:Input
    abstract val expectedVersion: Property<String>

    @get:Input
    abstract val minecraft: Property<String>

    @get:Input
    abstract val java: Property<Int>

    @get:Input
    abstract val requiredLicenses: ListProperty<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun verify() {
        val jar = modJar.get().asFile
        val problems = mutableListOf<String>()
        ZipFile(jar).use { zip ->
            val entries = zip.entries().asSequence().map { it.name }.toSet()
            fun text(entry: String): String? = zip.getEntry(entry)?.let { zip.getInputStream(it).bufferedReader().readText() }
            fun json(entry: String): Map<*, *>? = text(entry)?.let { content ->
                runCatching { JsonSlurper().parseText(content) as? Map<*, *> }.getOrNull()
                    ?: null.also { problems += "$entry is not a JSON object" }
            }

            val metadata = json(FabricModLayout.MOD_METADATA)
            if (metadata == null) {
                problems += "missing ${FabricModLayout.MOD_METADATA}"
            } else {
                problems += metadataProblems(metadata, entries)
            }

            val mixins = json(FabricModLayout.MIXIN_CONFIG)
            if (mixins == null) {
                problems += "missing ${FabricModLayout.MIXIN_CONFIG}"
            } else {
                problems += mixinProblems(mixins, entries)
            }

            problems += payloadPinProblems(text("$PIN_DIRECTORY/${EmbeddedPayloadPin.FILE_NAME}"))
            entries.filter { it.startsWith("$PIN_DIRECTORY/") && !it.endsWith("/") && it != "$PIN_DIRECTORY/${EmbeddedPayloadPin.FILE_NAME}" }
                .forEach { problems += "$it must not ship; the embedded server is downloaded" }

            FORBIDDEN_PREFIXES.forEach { (prefix, label) ->
                if (entries.any { it.startsWith(prefix) }) problems += "$label ($prefix) must not ship in a Fabric mod"
            }
            REQUIRED_CLASSES.filter { it !in entries }.forEach { problems += "missing shaded class $it" }
            (listOf("LICENSE", "THIRD_PARTY_NOTICES.md", "gg/modl/update/release-keys.txt") +
                requiredLicenses.get().map { "$LICENSES_DIRECTORY/$it" })
                .filter { it !in entries }
                .forEach { problems += "missing $it" }
        }
        if (problems.isNotEmpty()) {
            throw GradleException("${jar.name} failed verification:\n" + problems.joinToString("\n") { "  $it" })
        }
        report.get().asFile.writeText("${jar.name}: Minecraft ${minecraft.get()}, Java ${java.get()}, modl ${expectedVersion.get()}\n")
    }

    private fun metadataProblems(metadata: Map<*, *>, entries: Set<String>): List<String> {
        val problems = mutableListOf<String>()
        if (metadata["version"] != expectedVersion.get()) problems += "${FabricModLayout.MOD_METADATA} version is not ${expectedVersion.get()}"
        if (metadata["environment"] != "server") problems += "${FabricModLayout.MOD_METADATA} must declare environment server"
        val depends = metadata["depends"] as? Map<*, *> ?: emptyMap<Any, Any>()
        if (depends["minecraft"] != minecraft.get()) problems += "${FabricModLayout.MOD_METADATA} must depend on Minecraft ${minecraft.get()}"
        if (depends["java"] != ">=${java.get()}") problems += "${FabricModLayout.MOD_METADATA} must require Java ${java.get()}"
        if (FabricModLayout.PACKET_EVENTS_MOD in depends) {
            problems += "${FabricModLayout.MOD_METADATA} must not hard-depend on PacketEvents; modl offers text menus without it"
        }
        val servers = (metadata["entrypoints"] as? Map<*, *>)?.get("server") as? List<*> ?: emptyList<Any>()
        if (servers != listOf(FabricModLayout.SERVER_ENTRYPOINT)) problems += "${FabricModLayout.MOD_METADATA} must name ${FabricModLayout.SERVER_ENTRYPOINT} as its only server entrypoint"
        servers.filterIsInstance<String>().map(::classEntry).filter { it !in entries }
            .forEach { problems += "the server entrypoint $it is not in the jar" }
        if (metadata["mixins"] != listOf(FabricModLayout.MIXIN_CONFIG)) problems += "${FabricModLayout.MOD_METADATA} must list ${FabricModLayout.MIXIN_CONFIG}"
        return problems
    }

    private fun mixinProblems(mixins: Map<*, *>, entries: Set<String>): List<String> {
        val problems = mutableListOf<String>()
        if (mixins["package"] != FabricModLayout.MIXIN_PACKAGE) problems += "${FabricModLayout.MIXIN_CONFIG} must use package ${FabricModLayout.MIXIN_PACKAGE}"
        if (mixins["compatibilityLevel"] != "JAVA_${java.get()}") problems += "${FabricModLayout.MIXIN_CONFIG} must target JAVA_${java.get()}"
        val classes = mixins["server"] as? List<*> ?: emptyList<Any>()
        if (classes.isEmpty()) problems += "${FabricModLayout.MIXIN_CONFIG} lists no server mixins"
        classes.filterIsInstance<String>().map { classEntry("${FabricModLayout.MIXIN_PACKAGE}.$it") }
            .filter { it !in entries }
            .forEach { problems += "the mixin $it is listed but not in the jar" }
        val refmap = mixins["refmap"] as? String
        if (refmap != null && refmap !in entries) problems += "${FabricModLayout.MIXIN_CONFIG} names the missing refmap $refmap"
        return problems
    }

    private fun payloadPinProblems(content: String?): List<String> {
        val archive = payload.files.singleOrNull() ?: return listOf("expected one embedded server payload, found ${payload.files.map { it.name }}")
        if (content == null) return listOf("missing $PIN_DIRECTORY/${EmbeddedPayloadPin.FILE_NAME}")
        val pin = runCatching { EmbeddedPayloadPin.parse(content) }.getOrElse { return listOf("$PIN_DIRECTORY/${EmbeddedPayloadPin.FILE_NAME}: ${it.message}") }
        val problems = mutableListOf<String>()
        if (pin.version != expectedVersion.get()) problems += "the payload pin names modl ${pin.version}, not ${expectedVersion.get()}"
        if (pin.fileName != archive.name) problems += "the payload pin names ${pin.fileName}, but the build made ${archive.name}"
        if (pin.sha256 != archive.sha256().toHex() || pin.size != archive.length()) problems += "the payload pin does not match ${archive.name}"
        return problems
    }

    private fun classEntry(binaryName: String): String = binaryName.replace('.', '/') + ".class"

    private companion object {
        const val PIN_DIRECTORY = "modl-server"
        const val LICENSES_DIRECTORY = "META-INF/licenses"

        val FORBIDDEN_PREFIXES = listOf(
            "com/google/protobuf/" to "unrelocated protobuf classes",
            "com/google/gson/" to "unrelocated Gson classes",
            "com/google/common/" to "Guava classes (Minecraft provides Guava)",
            "com/buf/validate/" to "unrelocated buf.validate classes",
            "org/yaml/snakeyaml/" to "unrelocated snakeyaml classes",
            "org/java_websocket/" to "unrelocated Java-WebSocket classes",
            "revxrsal/" to "unrelocated Lamp classes",
            "com/alessiodp/libby/" to "unrelocated libby classes",
            "dev/simplix/" to "unrelocated cirrus classes",
            "io/github/_4drian3d/" to "unrelocated SignedVelocity classes",
            "com/mojang/" to "Minecraft library classes",
            "org/slf4j/" to "slf4j classes (Minecraft provides slf4j)",
            "com/github/retrooper/" to "PacketEvents API classes",
            "io/github/retrooper/" to "PacketEvents platform classes",
            "net/kyori/" to "adventure classes",
            "net/minecraft/" to "Minecraft classes",
            "net/fabricmc/" to "Fabric classes",
            "org/bukkit/" to "Bukkit classes",
            "com/velocitypowered/" to "Velocity classes",
            "net/md_5/" to "BungeeCord classes",
            "gg/modl/backend/" to "embedded server classes",
            "gg/modl/minecraft/spigot/" to "Spigot platform classes",
            "gg/modl/minecraft/velocity/" to "Velocity platform classes",
            "gg/modl/minecraft/bungee/" to "BungeeCord platform classes",
            "gg/modl/minecraft/replay/recording/" to "the replay recorder (Fabric servers record no replays)",
            "modl-libs/" to "runtime-loaded libraries (a Fabric mod shades its libraries)",
        )

        val REQUIRED_CLASSES = listOf(
            "gg/modl/libs/protobuf/Message.class",
            "gg/modl/libs/gson/Gson.class",
            "gg/modl/libs/snakeyaml/Yaml.class",
            "gg/modl/libs/websocket/client/WebSocketClient.class",
            "gg/modl/libs/lamp/Lamp.class",
            "gg/modl/libs/cirrus/common/CirrusRegistration.class",
            "gg/modl/proto/modl/v1/PlayerLoginRequest.class",
        )
    }
}
