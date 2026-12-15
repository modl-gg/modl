package gg.modl.build.release

import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters

abstract class ReleasePolicyText : ValueSource<String, ReleasePolicyText.Parameters> {
    interface Parameters : ValueSourceParameters {
        val file: RegularFileProperty
    }

    override fun obtain(): String {
        val file = parameters.file.get().asFile
        if (!file.isFile) {
            throw GradleException(
                "${file.path} is missing: every modl version needs its release policy in " +
                    "${ReleasePolicy.DIRECTORY}/<version>.properties (or -P${ReleaseProperties.POLICY}=<file>)"
            )
        }
        return file.readText(Charsets.UTF_8)
    }
}
