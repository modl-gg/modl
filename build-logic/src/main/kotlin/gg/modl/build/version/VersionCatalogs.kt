package gg.modl.build.version

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.MinimalExternalModuleDependency
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.getByType

val Project.versionCatalog: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

fun VersionCatalog.library(alias: String): Provider<MinimalExternalModuleDependency> =
    findLibrary(alias).orElseThrow { GradleException("Missing library alias '$alias' in gradle/libs.versions.toml") }

fun VersionCatalog.version(alias: String): String =
    findVersion(alias).orElseThrow { GradleException("Missing version alias '$alias' in gradle/libs.versions.toml") }.requiredVersion
