package gg.modl.build.release

object DockerfileJava {
    private val FROM = Regex("^\\s*FROM\\s+(?:--\\S+\\s+)*(\\S+)(?:\\s+AS\\s+(\\S+))?", RegexOption.IGNORE_CASE)
    private val RUNS = Regex("^\\s*(?:ENTRYPOINT|CMD)\\s", RegexOption.IGNORE_CASE)
    private val RUN = Regex("^\\s*RUN\\s", RegexOption.IGNORE_CASE)
    private val COPY = Regex("^\\s*COPY\\s+(.*)$", RegexOption.IGNORE_CASE)
    private val GRADLE = Regex("(?:^|[\\s/])gradlew(?:\\s|$)")
    private val INSTALLATION_PATHS = Regex("org\\.gradle\\.java\\.installations\\.paths=(\\S+)")
    private const val COPY_FROM = "--from="
    private const val REGISTRY_PATH = "(?:^|/)"
    private const val TAG_END = "(?:[-.@_]|$)"

    private val JAVA_IMAGES = listOf(
        Regex("${REGISTRY_PATH}eclipse-temurin:(\\d+)$TAG_END"),
        Regex("${REGISTRY_PATH}amazoncorretto:(\\d+)$TAG_END"),
        Regex("${REGISTRY_PATH}openjdk:(\\d+)$TAG_END"),
        Regex("${REGISTRY_PATH}sapmachine:(\\d+)$TAG_END"),
        Regex("${REGISTRY_PATH}ibm-semeru-runtimes:open-(?:jdk-)?(\\d+)$TAG_END"),
        Regex("${REGISTRY_PATH}azul/zulu-openjdk(?:-[a-z]+)?:(\\d+)$TAG_END"),
        Regex("${REGISTRY_PATH}bellsoft/liberica-[a-z-]+:(\\d+)$TAG_END"),
        Regex("${REGISTRY_PATH}openjdk/jdk:(\\d+)$TAG_END"),
        Regex("${REGISTRY_PATH}graalvm/(?:jdk|native-image)(?:-community)?:(\\d+)$TAG_END"),
        Regex("${REGISTRY_PATH}distroless/java(\\d+)(?:-[a-z0-9]+)*(?::|@|$)"),
    )

    private class Copy(val from: String, val destination: String)

    private class Stage(val image: String, val alias: String?) {
        var runsServer = false
        var runsGradle = false
        val copies = mutableListOf<Copy>()
        val installationPaths = mutableListOf<String>()
    }

    private enum class Role(val verb: String, val source: String) {
        SERVER("runs the server on", "modl.serverJava"),
        GRADLE("runs Gradle on", "toolchainVersion in gradle/gradle-daemon-jvm.properties"),
        TOOLCHAIN("supplies the Gradle toolchain with", "modl.serverJava"),
    }

    fun javaReleaseOf(image: String): Int? = JAVA_IMAGES.firstNotNullOfOrNull { it.find(image)?.groupValues?.get(1)?.toInt() }

    fun problems(dockerfile: String, serverJava: Int, gradleJava: Int): List<String> {
        val stages = stagesOf(dockerfile)
        val running = stages.filter { stage -> chainOf(stage, stages).any(Stage::runsServer) }
        if (running.isEmpty()) return listOf("no stage has an ENTRYPOINT or CMD, so the image that runs the server cannot be found")
        val gradleStages = stages.filter(Stage::runsGradle)
        val toolchainStages = gradleStages.flatMap { stage ->
            stage.copies.filter { it.destination in stage.installationPaths }.mapNotNull { copy -> stages.lastOrNull { it.alias.equals(copy.from, ignoreCase = true) } }
        }
        val expectations = running.map { Triple(it, Role.SERVER, serverJava) } +
            gradleStages.map { Triple(it, Role.GRADLE, gradleJava) } +
            toolchainStages.map { Triple(it, Role.TOOLCHAIN, serverJava) }
        return expectations.map { (stage, role, java) -> Triple(chainOf(stage, stages).last().image, role, java) }
            .distinct()
            .mapNotNull { (image, role, expected) -> problemOf(image, role, expected) }
    }

    private fun problemOf(image: String, role: Role, expected: Int): String? = when (val java = javaReleaseOf(image)) {
        null -> "FROM $image ${role.verb} a Java release that cannot be read from the image name; use a known Java image such as eclipse-temurin:$expected-jdk"
        expected -> null
        else -> "FROM $image ${role.verb} Java $java, but ${role.source} is $expected"
    }

    private fun instructionsOf(dockerfile: String): List<String> {
        val instructions = mutableListOf<String>()
        val current = StringBuilder()
        dockerfile.lines().forEach { line ->
            val trimmed = line.trimEnd()
            if (trimmed.endsWith("\\")) {
                current.append(trimmed.dropLast(1)).append(' ')
            } else {
                instructions += current.append(trimmed).toString()
                current.clear()
            }
        }
        if (current.isNotEmpty()) instructions += current.toString()
        return instructions
    }

    private fun stagesOf(dockerfile: String): List<Stage> {
        val stages = mutableListOf<Stage>()
        instructionsOf(dockerfile).forEach { instruction ->
            val from = FROM.find(instruction)
            val stage = stages.lastOrNull()
            when {
                from != null -> stages += Stage(from.groupValues[1], from.groupValues[2].ifEmpty { null })
                stage == null -> Unit
                RUNS.containsMatchIn(instruction) -> stage.runsServer = true
                RUN.containsMatchIn(instruction) -> {
                    if (GRADLE.containsMatchIn(instruction)) stage.runsGradle = true
                    INSTALLATION_PATHS.findAll(instruction).forEach { stage.installationPaths += it.groupValues[1].split(',') }
                }
                else -> COPY.find(instruction)?.let { copyOf(it.groupValues[1]) }?.let { stage.copies += it }
            }
        }
        return stages
    }

    private fun copyOf(arguments: String): Copy? {
        val words = arguments.trim().split(Regex("\\s+"))
        val from = words.firstOrNull { it.startsWith(COPY_FROM) }?.removePrefix(COPY_FROM) ?: return null
        val paths = words.filterNot { it.startsWith("--") }
        return if (paths.size < 2) null else Copy(from, paths.last().trimEnd('/'))
    }

    private fun chainOf(stage: Stage, stages: List<Stage>): List<Stage> {
        val chain = mutableListOf(stage)
        while (true) {
            val current = chain.last()
            val base = stages.take(stages.indexOf(current)).lastOrNull { it.alias.equals(current.image, ignoreCase = true) }
            if (base == null || base in chain) return chain
            chain += base
        }
    }
}
