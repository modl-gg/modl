package gg.modl.minecraft.core.command;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfiguredCommandAliasesTest {

    @Test
    void resolveCommandValuesUsesConfiguredAliasesAndDropsDisabledRoots() {
        Map<String, String> rawAliases = new LinkedHashMap<>();
        rawAliases.put("staffmode", "staffmode|modmode|sm|mm");
        rawAliases.put("pardon", "pardon|forgive");
        rawAliases.put("unban", "");
        rawAliases.put("unmute", "unmute");

        ConfiguredCommandAliases aliases = new ConfiguredCommandAliases(rawAliases);

        assertArrayEquals(
            new String[] { "staffmode", "modmode", "sm", "mm" },
            aliases.resolveCommandValues("staffmode")
        );
        assertArrayEquals(
            new String[] { "pardon", "forgive", "unmute" },
            aliases.resolveCommandValues("pardon", "unban", "unmute")
        );
    }

    @Test
    void reportsEnabledStateAndPrimaryAlias() {
        Map<String, String> rawAliases = new LinkedHashMap<>();
        rawAliases.put("punishment_action", "punishment-action");
        rawAliases.put("notes", "");

        ConfiguredCommandAliases aliases = new ConfiguredCommandAliases(rawAliases);

        assertEquals("punishment-action", aliases.primaryAlias("punishment_action"));
        assertEquals("punishment-action", aliases.nameOf("punishment_action"));
        assertEquals("notes", aliases.nameOf("notes"));
        assertTrue(aliases.isEnabled("punishment_action"));
        assertFalse(aliases.isEnabled("notes"));
        assertTrue(aliases.anyEnabled("notes", "punishment_action"));
        assertFalse(aliases.anyEnabled("notes"));
    }

    @Test
    void aNamespacedAliasIsTheLabelThePlatformRegistersUnderItsOwnNamespace() {
        Map<String, String> rawAliases = new LinkedHashMap<>();
        rawAliases.put("punishment_action", "modl:punishment-action| modl:pa |pa");
        rawAliases.put("notes", "modl:");

        ConfiguredCommandAliases aliases = new ConfiguredCommandAliases(rawAliases);

        assertEquals("punishment-action", aliases.primaryAlias("punishment_action"));
        assertArrayEquals(new String[] { "punishment-action", "pa" }, aliases.resolveCommandValues("punishment_action"));
        assertFalse(aliases.isEnabled("notes"));
    }
}
