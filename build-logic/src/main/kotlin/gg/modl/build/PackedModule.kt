package gg.modl.build

import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import java.io.Serializable

data class PackedModule(
    val fileName: String,
    val component: String,
    val host: ModuleHost?,
    val vendored: Set<VendoredComponent>,
) : Serializable {
    companion object {
        fun of(artifacts: Collection<ResolvedArtifactResult>): List<PackedModule> = artifacts.map { artifact ->
            val id = artifact.id.componentIdentifier
            if (id is ProjectComponentIdentifier) {
                val attributes = artifact.variant.attributes
                PackedModule(
                    artifact.file.name,
                    id.buildTreePath,
                    attributes.getAttribute(ModuleHost.ATTRIBUTE)?.let(ModuleHost::valueOf),
                    VendoredComponent.decode(attributes.getAttribute(VendoredComponent.ATTRIBUTE)),
                )
            } else {
                PackedModule(artifact.file.name, id.displayName, null, emptySet())
            }
        }.sortedBy(PackedModule::component)
    }
}
