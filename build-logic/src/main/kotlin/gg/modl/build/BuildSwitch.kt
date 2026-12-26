package gg.modl.build

import org.gradle.api.GradleException
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory

object BuildSwitch {
    fun parse(name: String, value: String): Boolean = when (value) {
        "", "true" -> true
        "false" -> false
        else -> throw GradleException("-P$name=$value is not a build switch value; use -P$name, -P$name=true, or -P$name=false")
    }
}

fun ProviderFactory.buildSwitch(name: String): Provider<Boolean> =
    gradleProperty(name).map { BuildSwitch.parse(name, it) }.orElse(false)
