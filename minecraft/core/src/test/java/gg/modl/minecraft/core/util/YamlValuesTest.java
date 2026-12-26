package gg.modl.minecraft.core.util;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class YamlValuesTest {
    @Test
    void aWholeNumberIsReadFromANumberOrItsDigits() {
        assertEquals(Integer.valueOf(12), YamlValues.coerceInt(12));
        assertEquals(Integer.valueOf(12), YamlValues.coerceInt(" 12 "));
        assertEquals(Integer.valueOf(-3), YamlValues.coerceInt("-3"));
        assertNull(YamlValues.coerceInt("twelve"));
        assertNull(YamlValues.coerceInt(true));
        assertNull(YamlValues.coerceInt(null));
        assertEquals(7, YamlValues.coerceInt("twelve", 7));
        assertEquals(12, YamlValues.coerceInt("12", 7));
    }

    @Test
    void aSwitchIsReadFromEveryYamlSwitchWord() {
        for (Object on : Arrays.asList(true, "true", "Yes", " on ", "1", 1)) {
            assertEquals(true, YamlValues.coerceBoolean(on), String.valueOf(on));
        }
        for (Object off : Arrays.asList(false, "false", "No", "OFF", "0", 0)) {
            assertEquals(false, YamlValues.coerceBoolean(off), String.valueOf(off));
        }
        assertNull(YamlValues.coerceBoolean("maybe"));
        assertNull(YamlValues.coerceBoolean(null));
        assertTrue(YamlValues.coerceBoolean("maybe", true));
        assertFalse(YamlValues.coerceBoolean("off", true));
    }

    @Test
    void aNestedSwitchFollowsTheSameWords() {
        assertTrue(YamlValues.nestedBool(Collections.singletonMap("proxy", Collections.singletonMap("enabled", "yes")),
                "proxy.enabled", false));
        assertTrue(YamlValues.nestedBool(Collections.singletonMap("proxy", "text"), "proxy.enabled", true));
    }

    @Test
    void everyKeyOfAMappingBecomesATextInItsOrder() {
        Map<Object, Object> parsed = new LinkedHashMap<>();
        parsed.put(3, "slot");
        parsed.put(true, "switch");
        parsed.put(null, "nothing");
        parsed.put("text", null);

        Map<String, Object> keyed = YamlValues.stringKeyed(parsed);

        assertEquals(Arrays.asList("3", "true", "null", "text"), new ArrayList<>(keyed.keySet()));
        assertEquals(Arrays.asList("slot", "switch", "nothing", null), new ArrayList<>(keyed.values()));
    }

    @Test
    void listItemsBecomeTexts() {
        assertEquals(Arrays.asList("a", "5", ""), YamlValues.coerceStringList(Arrays.asList("a", 5, null)));
        assertEquals(Collections.emptyList(), YamlValues.coerceStringList("a"));
    }
}
