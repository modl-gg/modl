package gg.modl.build.mods

object AdapterFamilies {
    private val V1_21 = MinecraftRelease.of("1.21")
    private val V1_21_4 = MinecraftRelease.of("1.21.4")
    private val V1_21_11 = MinecraftRelease.of("1.21.11")
    private val V26 = MinecraftRelease.of("26")
    private val V26_3 = MinecraftRelease.of("26.3")
    private val V26_4 = MinecraftRelease.of("26.4")

    private val FAMILIES = listOf(
        AdapterFamily("era-1-20", until = V1_21),
        AdapterFamily("era-1-21", since = V1_21),
        AdapterFamily("pre-1-21-4", until = V1_21_4),
        AdapterFamily("post-1-21-4", since = V1_21_4),
        AdapterFamily("pre-1-21-11", until = V1_21_11),
        AdapterFamily("post-1-21-11", since = V1_21_11),
        AdapterFamily("pre-26", until = V26),
        AdapterFamily("post-26", since = V26),
        AdapterFamily("pre-26-3", until = V26_3),
        AdapterFamily("post-26-3", since = V26_3),
        AdapterFamily("play-c2s", since = V1_21, until = V26),
        AdapterFamily("commands-parse-results", since = V1_21, until = V26_4),
        AdapterFamily("commands-brigadier-nodes", until = V26_4),
        AdapterFamily("commands-parse-box", since = V26_4),
    )

    val names: List<String>
        get() = FAMILIES.map(AdapterFamily::name)

    fun of(release: MinecraftRelease): List<String> = FAMILIES.filter { it.covers(release) }.map(AdapterFamily::name)

    private class AdapterFamily(val name: String, private val since: MinecraftRelease? = null, private val until: MinecraftRelease? = null) {
        fun covers(release: MinecraftRelease): Boolean = (since == null || release >= since) && (until == null || release < until)
    }
}
