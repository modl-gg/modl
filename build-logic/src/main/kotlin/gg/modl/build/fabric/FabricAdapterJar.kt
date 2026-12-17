package gg.modl.build.fabric

import gg.modl.build.ArchiveEntries
import org.gradle.api.GradleException
import java.io.File

class FabricAdapterJar private constructor(val fileName: String, val id: String, val minecraft: String, val java: Int) {
    val nestedPath: String
        get() = "${FabricModLayout.NESTED_JARS_DIRECTORY}/$fileName"

    companion object {
        private val JAVA_FLOOR = Regex(">=([0-9]+)")

        val RELEASE_ORDER: Comparator<FabricAdapterJar> = Comparator { first, second ->
            val left = first.minecraft.split('.').map { it.toIntOrNull() ?: 0 }
            val right = second.minecraft.split('.').map { it.toIntOrNull() ?: 0 }
            (0 until maxOf(left.size, right.size)).asSequence()
                .map { index -> left.getOrElse(index) { 0 }.compareTo(right.getOrElse(index) { 0 }) }
                .firstOrNull { it != 0 } ?: first.minecraft.compareTo(second.minecraft)
        }

        fun read(file: File): FabricAdapterJar = of(ArchiveEntries.read(file))
            ?: throw GradleException("${file.name} is not a modl Fabric adapter: its ${FabricModLayout.MOD_METADATA} names no id, Minecraft version, or Java floor")

        fun of(archive: ArchiveEntries): FabricAdapterJar? {
            val metadata = archive.json(FabricModLayout.MOD_METADATA) ?: return null
            val depends = metadata["depends"] as? Map<*, *> ?: return null
            val id = metadata["id"] as? String ?: return null
            val minecraft = depends[FabricModLayout.MINECRAFT_MOD] as? String ?: return null
            val java = (depends[FabricModLayout.JAVA_MOD] as? String)?.let(JAVA_FLOOR::matchEntire)?.groupValues?.get(1)?.toInt()
                ?: return null
            return FabricAdapterJar(archive.name, id, minecraft, java)
        }
    }
}
