package gg.modl.build.fabric

import gg.modl.build.PackageRelocation
import gg.modl.build.PluginRelocations

object FabricRelocations {
    private const val SHADED = "FABRIC_MOD"

    val SHADED_ONLY = listOf(
        PackageRelocation("com.alessiodp.libby", "gg.modl.libs.libby", providedBy = SHADED),
        PackageRelocation("dev.simplix.cirrus", "gg.modl.libs.cirrus", providedBy = SHADED),
        PackageRelocation("io.github._4drian3d.signedvelocity", "gg.modl.libs.signedvelocity", providedBy = SHADED),
    )

    val ALL = PluginRelocations.SHARED_CLASS_LOADER + SHADED_ONLY
}
