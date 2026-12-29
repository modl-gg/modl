package gg.modl.build.jar

import gg.modl.build.license.VendoredComponent

object ModlPackages {
    const val ROOT = "gg.modl"

    val SHIPPED: List<String> = listOf(ROOT) + VendoredComponent.entries.map(VendoredComponent::packageName)
}
