package gg.modl.build.mods

import org.gradle.api.GradleException

class MinecraftRelease private constructor(private val parts: List<Int>) : Comparable<MinecraftRelease> {
    val major: Int
        get() = parts[0]

    override fun compareTo(other: MinecraftRelease): Int =
        (0 until maxOf(parts.size, other.parts.size)).asSequence()
            .map { index -> parts.getOrElse(index) { 0 }.compareTo(other.parts.getOrElse(index) { 0 }) }
            .firstOrNull { it != 0 } ?: 0

    override fun equals(other: Any?): Boolean = other is MinecraftRelease && parts == other.parts

    override fun hashCode(): Int = parts.hashCode()

    override fun toString(): String = parts.joinToString(".")

    companion object {
        private val WHOLE_NUMBER = Regex("[0-9]+")

        fun of(version: String): MinecraftRelease = parse(version) ?: throw GradleException("'$version' is not a Minecraft release")

        fun parse(version: String): MinecraftRelease? {
            val parts = version.split('.').map { part -> part.takeIf(WHOLE_NUMBER::matches)?.toIntOrNull() ?: return null }
            return MinecraftRelease(parts.take(1) + parts.drop(1).dropLastWhile { it == 0 })
        }
    }
}
