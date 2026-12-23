package gg.modl.build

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
        const val MINECRAFT_RUNTIME_RELEASE = 8
        const val NULL_MARKED_PACKAGES = ModlPackages.ROOT

        fun serverJava(providers: ProviderFactory): Provider<Int> =
            providers.gradleProperty(TOOLCHAIN_PROPERTY).map(String::toInt).orElse(providers.provider {
                throw GradleException("$TOOLCHAIN_PROPERTY is not set; the root gradle.properties sets it, a build outside the repository root passes -P$TOOLCHAIN_PROPERTY=<release>")
            })

        val DISABLED_BUG_CHECKS = listOf(
            "EmptyCatch",
            "ImmutableEnumChecker",
            "ReferenceEquality",
            "StringSplitter",
        )
    }
}
