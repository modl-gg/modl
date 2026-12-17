package gg.modl.build.mods

data class MinecraftRelease(private val parts: List<Int>) : Comparable<MinecraftRelease> {
    val major: Int
        get() = parts[0]

    override fun compareTo(other: MinecraftRelease): Int =
        (0 until maxOf(parts.size, other.parts.size)).asSequence()
            .map { index -> parts.getOrElse(index) { 0 }.compareTo(other.parts.getOrElse(index) { 0 }) }
            .firstOrNull { it != 0 } ?: 0

    override fun toString(): String = parts.joinToString(".")

    companion object {
        fun of(version: String): MinecraftRelease = MinecraftRelease(version.split('.').map(String::toInt))
    }
}
