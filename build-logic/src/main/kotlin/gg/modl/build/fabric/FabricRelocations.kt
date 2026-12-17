package gg.modl.build.fabric

import gg.modl.build.PackageRelocation
import gg.modl.build.PluginRelocations
import gg.modl.build.VendoredComponent

object FabricRelocations {
    private const val SHADED = "FABRIC_MOD"

    val SHADED_ONLY = listOf(
        PackageRelocation(VendoredComponent.LIBBY.packageName, "gg.modl.libs.libby", providedBy = SHADED),
        PackageRelocation(VendoredComponent.CIRRUS.packageName, "gg.modl.libs.cirrus", providedBy = SHADED),
        PackageRelocation(VendoredComponent.SIGNED_VELOCITY.packageName, "gg.modl.libs.signedvelocity", providedBy = SHADED),
    )

    val ALL = PluginRelocations.SHARED_CLASS_LOADER + SHADED_ONLY
}
