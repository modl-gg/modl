package gg.modl.build.release

import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.work.DisableCachingByDefault

@DisableCachingByDefault(because = "Assembling the envelope is cheaper than storing it")
abstract class WriteReleaseEnvelope : JavaExec() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val payload: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val signatures: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val keys: RegularFileProperty

    @get:OutputFile
    abstract val envelope: RegularFileProperty

    init {
        group = "distribution"
        description = "Writes the signed release envelope from the reviewed manifest and its signatures with SignedRelease"
        mainClass.set(MAIN_CLASS)
    }

    override fun exec() {
        setArgs(arguments())
        super.exec()
    }

    fun arguments(): List<String> = listOf(
        "--payload", payload.get().asFile.absolutePath,
        "--signatures", signatures.get().asFile.absolutePath,
        "--keys", keys.get().asFile.absolutePath,
        "--output", envelope.get().asFile.absolutePath,
    )

    companion object {
        const val MAIN_CLASS = "gg.modl.update.release.ReleaseEnvelopeTool"
    }
}
