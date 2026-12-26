package gg.modl.minecraft.core.config;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GuiSlotsTest {
    private final List<String> problems = new ArrayList<>();

    @Test
    void everySlotIsReadWithItsNumberAndTheOtherKeysAreLeftAlone() {
        Map<Integer, String> slots = parse("1: {name: a}\n'14': {name: b}\ninfo: text");

        assertEquals("{1=1 a, 14=14 b}", slots.toString());
        assertEquals(Collections.emptyList(), problems);
    }

    @Test
    void everyEntryThatIsSkippedIsReportedOnce() {
        Map<Integer, String> slots = parse("0: {name: a}\n1: {name: b}\n15: {name: c}\nfirst: {name: d}\n2: text\n3:");

        assertEquals(Collections.singletonMap(1, "1 b"), slots);
        assertEquals(Arrays.asList(
                "Skipping report GUI slot 0: the menu has the slots 1 to 14",
                "Skipping report GUI slot 15: the menu has the slots 1 to 14",
                "Skipping report GUI entry 'first': a slot is a number from 1 to 14",
                "Skipping report GUI slot 2: expected a mapping but got String",
                "Skipping report GUI slot 3: expected a mapping but got null"), problems);
    }

    @Test
    void aSlotTheMenuRefusesIsLeftOut() {
        assertEquals(Collections.singletonMap(2, "2 b"), parse("1: {}\n2: {name: b}"));
    }

    private Map<Integer, String> parse(String yaml) {
        Map<Object, Object> section = new Yaml().load(yaml);
        return GuiSlots.<String>parse(section, Collections.singleton("info"), "report", (slotNumber, settings) -> {
            Object name = settings.get("name");
            return name == null ? null : slotNumber + " " + name;
        }, problems::add);
    }
}
