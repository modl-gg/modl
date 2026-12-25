package gg.modl.build

import org.gradle.api.Project

object PayloadPinNormalization {
    fun ignoreIn(project: Project) {
        project.normalization.runtimeClasspath { ignore(PluginJarContents.EMBEDDED_PAYLOAD_PIN) }
    }
}
