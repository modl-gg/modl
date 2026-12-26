package gg.modl.minecraft.core.impl.menus.inspect;

import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse.PunishmentTypeData;
import gg.modl.minecraft.core.config.GuiSlots;
import gg.modl.minecraft.core.config.PunishGuiConfig;
import gg.modl.minecraft.core.config.PunishGuiConfig.PunishSlotConfig;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import lombok.Value;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

final class PunishMenuLayout {
    private static final String FALLBACK_ITEM = "minecraft:paper";

    private PunishMenuLayout() {
    }

    @Value
    static class Placement {
        int slotNumber;
        PunishmentTypeData type;
        String item;
        List<ChatText> description;

        String title() {
            return type.getName();
        }
    }

    static List<Placement> arrange(PunishGuiConfig config, List<PunishmentTypeData> types, Map<Integer, String> typeItems,
                                   LocaleManager locale) {
        Map<Integer, PunishmentTypeData> typesByOrdinal = new HashMap<>();
        for (PunishmentTypeData type : types) typesByOrdinal.put(type.getOrdinal(), type);

        Map<Integer, Placement> placements = new TreeMap<>();
        Set<Integer> emptySlots = new HashSet<>();
        Set<Integer> namedOrdinals = new HashSet<>();
        for (PunishSlotConfig slot : config.getSlots().values()) {
            Integer ordinal = slot.getOrdinal();
            if (ordinal != null) namedOrdinals.add(ordinal);
            if (!slot.isEnabled()) {
                emptySlots.add(slot.getSlotNumber());
                continue;
            }
            PunishmentTypeData type = ordinal == null ? null : typesByOrdinal.get(ordinal);
            if (type != null) placements.put(slot.getSlotNumber(), configured(slot, type, typeItems, locale));
        }

        Iterator<PunishmentTypeData> unplaced = types.stream()
                .filter(type -> type.getOrdinal() > PunishmentTypeClassifier.ORDINAL_BLACKLIST)
                .filter(type -> !namedOrdinals.contains(type.getOrdinal()))
                .sorted(Comparator.comparingInt(PunishmentTypeData::getOrdinal))
                .collect(Collectors.toList())
                .iterator();
        for (int slotNumber = 1; slotNumber <= GuiSlots.MAX && unplaced.hasNext(); slotNumber++) {
            if (placements.containsKey(slotNumber) || emptySlots.contains(slotNumber)) continue;
            PunishmentTypeData type = unplaced.next();
            placements.put(slotNumber, new Placement(slotNumber, type, defaultItem(type, typeItems),
                    PunishTypeLore.defaultDescription(type, locale)));
        }

        return new ArrayList<>(placements.values());
    }

    private static Placement configured(PunishSlotConfig slot, PunishmentTypeData type, Map<Integer, String> typeItems,
                                        LocaleManager locale) {
        String item = slot.getItem();
        List<String> description = slot.getDescription();
        return new Placement(slot.getSlotNumber(), type,
                item == null || item.isEmpty() ? defaultItem(type, typeItems) : item,
                description == null ? PunishTypeLore.defaultDescription(type, locale) : configuredLines(description));
    }

    private static List<ChatText> configuredLines(List<String> lines) {
        return lines.stream().map(ChatText::fromLegacy).collect(Collectors.toList());
    }

    private static String defaultItem(PunishmentTypeData type, Map<Integer, String> typeItems) {
        String item = typeItems.get(type.getOrdinal());
        return item == null || item.isEmpty() ? FALLBACK_ITEM : item;
    }
}
