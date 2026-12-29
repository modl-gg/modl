package gg.modl.build.jar

import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import java.io.Serializable
import gg.modl.build.license.ThirdPartyData
import gg.modl.build.license.VendoredComponent

data class PackedModule(
    val fileName: String,
    val component: String,
    val host: ModuleHost?,
    val vendored: Set<VendoredComponent>,
    val thirdPartyData: Set<ThirdPartyData>,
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
                    VendoredComponent.ATTRIBUTE.decode(attributes.getAttribute(VendoredComponent.ATTRIBUTE.attribute)),
                    ThirdPartyData.ATTRIBUTE.decode(attributes.getAttribute(ThirdPartyData.ATTRIBUTE.attribute)),
                )
            } else {
                PackedModule(artifact.file.name, id.displayName, null, emptySet(), emptySet())
            }
        }.sortedBy(PackedModule::component)
    }
}
