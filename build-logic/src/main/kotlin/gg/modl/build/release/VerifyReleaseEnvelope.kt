package gg.modl.build.release

import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.work.DisableCachingByDefault

@DisableCachingByDefault(because = "A verification runs every time it is asked for")
abstract class VerifyReleaseEnvelope : JavaExec() {
    @get:Input
    abstract val releaseVersion: Property<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val envelope: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val keys: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val payload: RegularFileProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val artifacts: DirectoryProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    @get:Optional
    abstract val imageJars: DirectoryProperty

    @get:Input
    @get:Optional
    abstract val imageDigest: Property<String>

    init {
        group = "verification"
        description = "Verifies a signed release envelope with the release keys and checks it against the reviewed manifest and the artifacts"
        mainClass.set(MAIN_CLASS)
    }

    override fun exec() {
        setArgs(arguments())
        super.exec()
    }

    fun arguments(): List<String> = buildList {
        add("--version")
        add(releaseVersion.get())
        add("--envelope")
        add(envelope.get().asFile.absolutePath)
        add("--keys")
        add(keys.get().asFile.absolutePath)
        add("--payload")
        add(payload.get().asFile.absolutePath)
        add("--artifacts")
        add(artifacts.get().asFile.absolutePath)
        imageJars.orNull?.let {
            add("--image-jars")
            add(it.asFile.absolutePath)
        }
        imageDigest.orNull?.let {
            add("--image-digest")
            add(it)
        }
    }

    companion object {
        const val MAIN_CLASS = "gg.modl.update.release.ReleaseEnvelopeCheck"
    }
}
