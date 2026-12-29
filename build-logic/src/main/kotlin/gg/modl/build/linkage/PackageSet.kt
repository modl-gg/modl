package gg.modl.build.linkage

import gg.modl.build.jar.ClassPaths

class PackageSet(packageNames: Collection<String>) {
    private val prefixes = packageNames.map(ClassPaths::packagePath)

    operator fun contains(internalName: String): Boolean = prefixes.any(internalName::startsWith)
}
