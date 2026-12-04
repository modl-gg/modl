package gg.modl.build

import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor

object LocaleKeys {
    fun leafKeysOf(text: String): Set<String> {
        val options = LoaderOptions().apply { isAllowDuplicateKeys = false }
        val root = Yaml(SafeConstructor(options)).load<Any?>(text)
        val keys = linkedSetOf<String>()
        collectLeafKeys(root, "", keys)
        return keys
    }

    private fun collectLeafKeys(value: Any?, path: String, sink: MutableSet<String>) {
        when (value) {
            is Map<*, *> -> value.forEach { (key, child) ->
                collectLeafKeys(child, if (path.isEmpty()) "$key" else "$path.$key", sink)
            }
            is List<*> -> value.forEachIndexed { index, child ->
                collectLeafKeys(child, "$path[$index]", sink)
            }
            else -> if (path.isNotEmpty()) sink.add(path)
        }
    }
}
