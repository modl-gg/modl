package gg.modl.build.jar

object ClassPaths {
    const val CLASS_SUFFIX = ".class"

    fun internalName(binaryName: String): String = binaryName.replace('.', '/')

    fun classEntry(binaryName: String): String = internalName(binaryName) + CLASS_SUFFIX

    fun packagePath(packageName: String): String = internalName(packageName) + "/"
}
