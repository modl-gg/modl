package gg.modl.minecraft.core.impl.menus.inspect;

import gg.modl.minecraft.api.VoiceScope;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse.PunishmentTypeData;
import gg.modl.minecraft.core.config.PunishGuiConfig;
import gg.modl.minecraft.core.config.PunishGuiConfig.PunishSlotConfig;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishMenuLayoutTest {
    private static final Map<Integer, String> NO_ITEMS = Collections.emptyMap();
    private static final LocaleManager LOCALE = new LocaleManager();
    private static final ChatText STAFF_DESCRIPTION = ChatText.fromLegacy("&7{staff-description}");

    @Test
    void thePackagedMenuShowsEveryDefaultTypeUnderItsLiveName() {
        List<PunishMenuLayout.Placement> placements = PunishMenuLayout.arrange(
                PunishGuiConfig.createDefault(), defaultTypes(), NO_ITEMS, LOCALE);

        assertEquals(12, placements.size());
        assertEquals(Arrays.asList(6, 7, 8, 12, 13, 14, 9, 10, 11, 15, 16, 17), ordinals(placements));
        assertEquals(Arrays.asList(1, 2, 3, 5, 6, 7, 8, 9, 10, 12, 13, 14), slots(placements));
        assertEquals("minecraft:feather", placements.get(0).getItem());
    }

    @Test
    void aTypeRenamedInThePanelKeepsItsSlotUnderTheNewName() {
        List<PunishmentTypeData> types = defaultTypes();
        types.set(7, type("Anti Social Five", "Social", 7));

        PunishMenuLayout.Placement slot2 = placementAt(
                PunishMenuLayout.arrange(PunishGuiConfig.createDefault(), types, NO_ITEMS, LOCALE), 2);

        assertEquals("Anti Social Five", slot2.title());
        assertEquals(7, slot2.getType().getOrdinal());
    }

    @Test
    void aTypeAddedInThePanelTakesTheFirstFreeSlot() {
        List<PunishmentTypeData> types = defaultTypes();
        types.add(type("S5 Spam", "Social", 18));
        types.add(type("S5 Second", "Gameplay", 19));

        List<PunishMenuLayout.Placement> placements = PunishMenuLayout.arrange(
                PunishGuiConfig.createDefault(), types, mapOf(18, "minecraft:slime_ball"), LOCALE);

        PunishMenuLayout.Placement spam = placementAt(placements, 4);
        assertEquals("S5 Spam", spam.title());
        assertEquals("minecraft:slime_ball", spam.getItem());
        assertEquals(Arrays.asList(STAFF_DESCRIPTION, ChatText.empty(), ChatText.fromLegacy("{social-status-line}"), ChatText.empty(), ChatText.fromLegacy("{click-hint}")),
                spam.getDescription());

        PunishMenuLayout.Placement second = placementAt(placements, 11);
        assertEquals("S5 Second", second.title());
        assertEquals("minecraft:paper", second.getItem());
        assertEquals(Arrays.asList(STAFF_DESCRIPTION, ChatText.empty(), ChatText.fromLegacy("{gameplay-status-line}"), ChatText.empty(), ChatText.fromLegacy("{click-hint}")),
                second.getDescription());
    }

    @Test
    void aTypeDeletedInThePanelLeavesItsSlotFreeForAnother() {
        List<PunishmentTypeData> types = defaultTypes();
        types.remove(11);
        types.add(type("Newest", "Social", 18));
        types.add(type("Newer", "Social", 19));
        types.add(type("Overflow", "Social", 20));

        List<PunishMenuLayout.Placement> placements = PunishMenuLayout.arrange(
                PunishGuiConfig.createDefault(), types, NO_ITEMS, LOCALE);

        assertEquals("Newest", placementAt(placements, 4).title());
        assertEquals("Newer", placementAt(placements, 10).title());
        assertEquals("Overflow", placementAt(placements, 11).title());
        assertEquals(14, placements.size());
    }

    @Test
    void typesBeyondTheFourteenSlotsAreLeftOut() {
        List<PunishmentTypeData> types = defaultTypes();
        for (int ordinal = 18; ordinal < 22; ordinal++) types.add(type("Extra " + ordinal, "Social", ordinal));

        List<PunishMenuLayout.Placement> placements = PunishMenuLayout.arrange(
                PunishGuiConfig.createDefault(), types, NO_ITEMS, LOCALE);

        assertEquals(14, placements.size());
        assertTrue(ordinals(placements).containsAll(Arrays.asList(18, 19)));
        assertFalse(ordinals(placements).contains(20));
    }

    @Test
    void administrativeTypesNeverFillFreeSlots() {
        List<PunishMenuLayout.Placement> placements = PunishMenuLayout.arrange(
                new PunishGuiConfig(), defaultTypes(), NO_ITEMS, LOCALE);

        assertEquals(12, placements.size());
        assertTrue(ordinals(placements).stream().allMatch(ordinal -> ordinal > 5));
        assertEquals(Integer.valueOf(1), slots(placements).get(0));
        assertEquals(6, placements.get(0).getType().getOrdinal());
    }

    @Test
    void aDisabledSlotStaysEmptyAndHidesTheTypeItNames() {
        PunishGuiConfig config = new PunishGuiConfig();
        config.getSlots().put(1, slot(1, false, 6));
        config.getSlots().put(2, slot(2, false, null));

        List<PunishMenuLayout.Placement> placements = PunishMenuLayout.arrange(config, defaultTypes(), NO_ITEMS, LOCALE);

        assertFalse(ordinals(placements).contains(6));
        assertFalse(slots(placements).contains(1));
        assertFalse(slots(placements).contains(2));
        assertEquals(7, placements.get(0).getType().getOrdinal());
        assertEquals(3, placements.get(0).getSlotNumber());
    }

    @Test
    void aConfiguredSlotWithoutItemOrDescriptionUsesTheTypeDefaults() {
        PunishGuiConfig config = new PunishGuiConfig();
        config.getSlots().put(5, slot(5, true, 3));

        PunishMenuLayout.Placement placement = placementAt(
                PunishMenuLayout.arrange(config, defaultTypes(), mapOf(3, "minecraft:barrier"), LOCALE), 5);

        assertEquals(3, placement.getType().getOrdinal());
        assertEquals("minecraft:barrier", placement.getItem());
        assertEquals(Arrays.asList(STAFF_DESCRIPTION, ChatText.empty(), ChatText.fromLegacy("{click-hint}")), placement.getDescription());
    }

    private static PunishMenuLayout.Placement placementAt(List<PunishMenuLayout.Placement> placements, int slotNumber) {
        return placements.stream()
                .filter(placement -> placement.getSlotNumber() == slotNumber)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Nothing placed in slot " + slotNumber));
    }

    private static List<Integer> ordinals(List<PunishMenuLayout.Placement> placements) {
        return placements.stream().map(placement -> placement.getType().getOrdinal()).collect(Collectors.toList());
    }

    private static List<Integer> slots(List<PunishMenuLayout.Placement> placements) {
        return placements.stream().map(PunishMenuLayout.Placement::getSlotNumber).collect(Collectors.toList());
    }

    private static PunishSlotConfig slot(int slotNumber, boolean enabled, Integer ordinal) {
        PunishSlotConfig slot = new PunishSlotConfig();
        slot.setSlotNumber(slotNumber);
        slot.setEnabled(enabled);
        slot.setOrdinal(ordinal);
        return slot;
    }

    private static List<PunishmentTypeData> defaultTypes() {
        List<PunishmentTypeData> types = new ArrayList<>();
        for (int ordinal = 0; ordinal <= 5; ordinal++) types.add(type("Administrative " + ordinal, "Administrative", ordinal));
        for (int ordinal = 6; ordinal <= 11; ordinal++) types.add(type("Social " + ordinal, "Social", ordinal));
        for (int ordinal = 12; ordinal <= 17; ordinal++) types.add(type("Gameplay " + ordinal, "Gameplay", ordinal));
        return types;
    }

    private static PunishmentTypeData type(String name, String category, int ordinal) {
        return new PunishmentTypeData(name, category, "", "", null, null, null, null, null,
                null, null, null, ordinal, ordinal, true, VoiceScope.UNKNOWN);
    }
}
