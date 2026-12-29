package gg.modl.minecraft.core.locale;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class YamlMergeUtilTest {
    private final List<String> rejected = new ArrayList<>();

    @Test
    void aTextOrAListReplacesATextOrAList() {
        assertEquals(yaml("a: [x, y]\nb: text\nc: 5"), merge("a: one\nb: [z]\nc: two", "a: [x, y]\nb: text\nc: 5"));
        assertEquals(Collections.emptyList(), rejected);
    }

    @Test
    void anEmptyEntryKeepsTheBundledTextWithoutAReport() {
        assertEquals(yaml("a: one\nb: {c: two}"), merge("a: one\nb: {c: two}", "a:\nb:"));
        assertEquals(Collections.emptyList(), rejected);
    }

    @Test
    void sectionsAreMergedAndNewEntriesAreKept() {
        assertEquals(yaml("a: {b: mine, c: two, d: new}\ne: {f: new}"),
                merge("a: {b: one, c: two}", "a: {b: mine, d: new}\ne: {f: new}"));
        assertEquals(Collections.emptyList(), rejected);
    }

    @Test
    void anEntryOfTheWrongFormKeepsTheBundledOneAndIsReportedWithItsPath() {
        assertEquals(yaml("a: {b: {c: one}, d: two}\ne: three"),
                merge("a: {b: {c: one}, d: two}\ne: three", "a: {b: text, d: {x: 1}}\ne: {y: 2}"));
        assertEquals(Arrays.asList("a.b", "a.d", "e"), rejected);
    }

    @Test
    void aNumericKeyOverridesTheSameWrittenKey() {
        assertEquals(yaml("a: {'1': mine}"), merge("a: {'1': one}", "a: {1: mine}"));
    }

    private Map<String, Object> merge(String bundled, String override) {
        return YamlMergeUtil.deepMerge(yaml(bundled), yaml(override), rejected::add);
    }

    private static Map<String, Object> yaml(String text) {
        return new Yaml().load(text);
    }
}
