package gg.modl.build.jvm

import gg.modl.build.jar.ModlPackages
import gg.modl.build.jar.ModuleHost
import gg.modl.build.license.ThirdPartyData
import gg.modl.build.license.VendoredComponent
import gg.modl.build.release.ReleaseProperties
import org.gradle.api.GradleException
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.provider.SetProperty

interface ModlJavaExtension {
    val toolchain: Property<Int>
    val release: Property<Int>
    val strictness: Property<JavaStrictness>
    val unmarkedPackages: SetProperty<String>
    val host: Property<ModuleHost>
    val vendored: SetProperty<VendoredComponent>
    val thirdPartyData: SetProperty<ThirdPartyData>

    companion object {
        const val TOOLCHAIN_PROPERTY = ReleaseProperties.SERVER_JAVA
        const val MINECRAFT_JAVA_PROPERTY = "modl.minecraftJava"
        const val VELOCITY_JAVA_PROPERTY = "modl.velocityJava"
        const val NULL_MARKED_PACKAGES = ModlPackages.ROOT

        fun serverJava(providers: ProviderFactory): Provider<Int> = javaRelease(providers, TOOLCHAIN_PROPERTY)

        fun minecraftJava(providers: ProviderFactory): Provider<Int> = javaRelease(providers, MINECRAFT_JAVA_PROPERTY)

        fun velocityJava(providers: ProviderFactory): Provider<Int> = javaRelease(providers, VELOCITY_JAVA_PROPERTY)

        private fun javaRelease(providers: ProviderFactory, property: String): Provider<Int> {
            val value = providers.gradleProperty(property)
            return providers.provider {
                value.orNull?.toInt()
                    ?: throw GradleException("$property is not set; the root gradle.properties sets it, a build outside the repository root passes -P$property=<release>")
            }
        }

        val DISABLED_BUG_CHECKS = listOf(
            "EmptyCatch",
            "ImmutableEnumChecker",
            "ReferenceEquality",
            "StringSplitter",
        )
    }
}
