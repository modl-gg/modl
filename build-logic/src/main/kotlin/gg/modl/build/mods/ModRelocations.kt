package gg.modl.build.mods

import gg.modl.build.jar.PackageRelocation
import gg.modl.build.jar.PluginRelocations
import gg.modl.build.license.VendoredComponent

object ModRelocations {
    private const val SHADED = "MOD_JAR"

    val SHADED_ONLY = listOf(
        PackageRelocation(VendoredComponent.LIBBY.packageName, "gg.modl.libs.libby", providedBy = SHADED),
        PackageRelocation(VendoredComponent.CIRRUS.packageName, "gg.modl.libs.cirrus", providedBy = SHADED),
        PackageRelocation(VendoredComponent.SIGNED_VELOCITY.packageName, "gg.modl.libs.signedvelocity", providedBy = SHADED),
    )

    val ALL = PluginRelocations.SHARED_CLASS_LOADER + SHADED_ONLY
}
