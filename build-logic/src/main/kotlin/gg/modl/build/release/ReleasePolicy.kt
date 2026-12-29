package gg.modl.build.release

import gg.modl.build.version.ReleaseVersions

data class ReleasePolicy(
    val critical: Boolean,
    val minUpgradeFrom: String,
    val minHostVersion: String? = null,
    val minLauncherVersion: String? = null,
    val revokedKeys: List<String> = emptyList(),
) {
    init {
        requireVersion(MIN_UPGRADE_FROM, minUpgradeFrom)
        minHostVersion?.let { requireVersion(REQUIRES_HOST, it) }
        minLauncherVersion?.let { requireVersion(REQUIRES_LAUNCHER, it) }
        revokedKeys.forEach { require(KEY_ID.matches(it)) { "$REVOKED_KEYS $it is not a key id of 16 lowercase hex characters" } }
    }

    fun toolArguments(): List<String> = buildList {
        add("--critical")
        add(critical.toString())
        add("--min-upgrade-from")
        add(minUpgradeFrom)
        minHostVersion?.let {
            add("--requires-host")
            add(it)
        }
        minLauncherVersion?.let {
            add("--requires-launcher")
            add(it)
        }
        if (revokedKeys.isNotEmpty()) {
            add("--revoke-keys")
            add(revokedKeys.joinToString(","))
        }
    }

    companion object {
        const val DIRECTORY = "releases"
        const val CRITICAL = "critical"
        const val MIN_UPGRADE_FROM = "minUpgradeFrom"
        const val REQUIRES_HOST = "requires.host"
        const val REQUIRES_LAUNCHER = "requires.launcher"
        const val REVOKED_KEYS = "revokedKeys"
        private val KEYS = setOf(CRITICAL, MIN_UPGRADE_FROM, REQUIRES_HOST, REQUIRES_LAUNCHER, REVOKED_KEYS)
        private val FLAGS = mapOf("true" to true, "false" to false)
        private val KEY_ID = Regex("[0-9a-f]{16}")

        fun fileName(version: String): String = "$version.properties"

        fun parse(text: String, source: String): ReleasePolicy {
            val values = linkedMapOf<String, String>()
            text.lines().map(String::trim).filter(String::isNotEmpty).forEach { line ->
                val separator = line.indexOf('=')
                require(separator > 0) { "$source: \"$line\" is not key=value" }
                val key = line.substring(0, separator).trim()
                val value = line.substring(separator + 1).trim()
                require(key in KEYS) { "$source: unknown key $key; the keys are ${KEYS.joinToString(", ")}" }
                require(values.put(key, value) == null) { "$source: $key is set twice" }
                require(value.isNotEmpty()) { "$source: $key is empty; leave an optional key out instead" }
            }
            val critical = values[CRITICAL] ?: throw IllegalArgumentException("$source: $CRITICAL is missing")
            return try {
                ReleasePolicy(
                    critical = FLAGS[critical] ?: throw IllegalArgumentException("$CRITICAL must be true or false"),
                    minUpgradeFrom = values[MIN_UPGRADE_FROM] ?: throw IllegalArgumentException("$MIN_UPGRADE_FROM is missing"),
                    minHostVersion = values[REQUIRES_HOST],
                    minLauncherVersion = values[REQUIRES_LAUNCHER],
                    revokedKeys = values[REVOKED_KEYS]?.split(",")?.map(String::trim).orEmpty(),
                )
            } catch (invalid: IllegalArgumentException) {
                throw IllegalArgumentException("$source: ${invalid.message}", invalid)
            }
        }

        private fun requireVersion(key: String, value: String) {
            require(ReleaseVersions.isReleaseVersion(value)) { "$key $value is not a MAJOR.MINOR.PATCH[-prerelease] release version" }
        }
    }
}
