package gg.modl.build

object ModlPackages {
    const val ROOT = "gg.modl"

    val SHIPPED: List<String> = listOf(ROOT) + VendoredComponent.entries.map(VendoredComponent::packageName)
}
