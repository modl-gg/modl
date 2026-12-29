package gg.modl.build.locale

import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor

object LocaleKeys {
    fun leavesOf(text: String): Map<String, String> {
        val options = LoaderOptions().apply { isAllowDuplicateKeys = false }
        val root = Yaml(SafeConstructor(options)).load<Any?>(text)
        val leaves = linkedMapOf<String, String>()
        collectLeaves(root, "", leaves)
        return leaves
    }

    private fun collectLeaves(value: Any?, path: String, sink: MutableMap<String, String>) {
        when (value) {
            is Map<*, *> -> value.forEach { (key, child) ->
                collectLeaves(child, if (path.isEmpty()) "$key" else "$path.$key", sink)
            }
            is List<*> -> value.forEachIndexed { index, child ->
                collectLeaves(child, "$path[$index]", sink)
            }
            else -> if (path.isNotEmpty()) sink[path] = value?.toString().orEmpty()
        }
    }
}
