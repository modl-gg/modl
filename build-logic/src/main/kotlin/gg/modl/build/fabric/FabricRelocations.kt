package gg.modl.build.fabric

import gg.modl.build.PackageRelocation
import gg.modl.build.PluginRelocations
import gg.modl.build.VendoredCode

object FabricRelocations {
    private const val SHADED = "FABRIC_MOD"

    val SHADED_ONLY = listOf(
        PackageRelocation(VendoredCode.LIBBY.packageName, "gg.modl.libs.libby", providedBy = SHADED),
        PackageRelocation(VendoredCode.CIRRUS.packageName, "gg.modl.libs.cirrus", providedBy = SHADED),
        PackageRelocation(VendoredCode.SIGNED_VELOCITY.packageName, "gg.modl.libs.signedvelocity", providedBy = SHADED),
    )

    val ALL = PluginRelocations.SHARED_CLASS_LOADER + SHADED_ONLY
}
