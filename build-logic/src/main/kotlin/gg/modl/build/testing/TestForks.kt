package gg.modl.build.testing

import org.gradle.api.GradleException
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory

object TestForks {
    const val PROPERTY = "modl.testForks"

    fun of(providers: ProviderFactory): Provider<Int> = providers.gradleProperty(PROPERTY)
        .map { parse(it) }
        .orElse(providers.provider { defaultFor(Runtime.getRuntime().availableProcessors()) })

    fun defaultFor(processors: Int): Int = (processors / 2).coerceAtLeast(1)

    fun parse(text: String): Int = text.trim().toIntOrNull()?.takeIf { it > 0 }
        ?: throw GradleException("$PROPERTY must be a whole number of at least 1, not '$text'")
}
