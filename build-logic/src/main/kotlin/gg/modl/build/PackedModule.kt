package gg.modl.build

import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import java.io.Serializable

data class PackedModule(val fileName: String, val component: String, val host: ModuleHost?) : Serializable {
    companion object {
        fun of(artifacts: Collection<ResolvedArtifactResult>): List<PackedModule> = artifacts.map { artifact ->
            val id = artifact.id.componentIdentifier
            if (id is ProjectComponentIdentifier) {
                val host = artifact.variant.attributes.getAttribute(ModuleHost.ATTRIBUTE)
                PackedModule(artifact.file.name, id.buildTreePath, host?.let(ModuleHost::valueOf))
            } else {
                PackedModule(artifact.file.name, id.displayName, null)
            }
        }.sortedBy(PackedModule::component)
    }
}
