package gg.modl.build.jvm

import org.gradle.api.GradleException
import java.io.StringReader
import java.util.Properties

object GradleDaemonJvm {
    const val FILE = "gradle/gradle-daemon-jvm.properties"
    private const val TOOLCHAIN_VERSION = "toolchainVersion"

    fun toolchainVersion(text: String): Int {
        val properties = Properties().apply { load(StringReader(text)) }
        return properties.getProperty(TOOLCHAIN_VERSION)?.trim()?.toIntOrNull()
            ?: throw GradleException("$FILE has no whole-number $TOOLCHAIN_VERSION")
    }
}
