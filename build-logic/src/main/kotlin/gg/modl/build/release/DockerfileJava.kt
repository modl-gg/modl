package gg.modl.build.release

object DockerfileJava {
    private val FROM = Regex("^\\s*FROM\\s+(?:--\\S+\\s+)*(\\S+)", RegexOption.IGNORE_CASE)
    private val TEMURIN = Regex("(?:^|/)eclipse-temurin:(\\d+)(?:[-.@]|$)")

    fun problems(dockerfile: String, serverJava: Int): List<String> {
        val javaImages = dockerfile.lines()
            .mapNotNull { FROM.find(it)?.groupValues?.get(1) }
            .mapNotNull { image -> TEMURIN.find(image)?.let { image to it.groupValues[1].toInt() } }
        if (javaImages.isEmpty()) {
            return listOf("no FROM line names an eclipse-temurin image, so its Java release cannot be checked")
        }
        return javaImages
            .filter { (_, java) -> java != serverJava }
            .map { (image, java) -> "FROM $image runs Java $java, but modl.serverJava is $serverJava" }
    }
}
