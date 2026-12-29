package gg.modl.build.version

object ReleaseVersions {
    private val SHAPE = Regex("(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})(?:-([0-9A-Za-z.]{1,32}))?")
    private val DIGITS = Regex("[0-9]+")
    private val NUMERIC_IDENTIFIER = Regex("0|[1-9][0-9]*")

    fun isReleaseVersion(version: String): Boolean {
        val match = SHAPE.matchEntire(version) ?: return false
        val prerelease = match.groups[4]?.value ?: return true
        return prerelease.split('.').all(::isPrereleaseIdentifier)
    }

    private fun isPrereleaseIdentifier(identifier: String): Boolean =
        identifier.isNotEmpty() && (!DIGITS.matches(identifier) || NUMERIC_IDENTIFIER.matches(identifier))
}
