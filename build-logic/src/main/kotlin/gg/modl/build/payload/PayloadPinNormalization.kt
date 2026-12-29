package gg.modl.build.payload

import gg.modl.build.jar.PluginJarContents
import org.gradle.api.Project

object PayloadPinNormalization {
    fun ignoreIn(project: Project) {
        project.normalization.runtimeClasspath { ignore(PluginJarContents.EMBEDDED_PAYLOAD_PIN) }
    }
}
