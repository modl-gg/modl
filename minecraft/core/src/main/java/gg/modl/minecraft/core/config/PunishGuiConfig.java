package gg.modl.minecraft.core.config;

import gg.modl.minecraft.core.config.yaml.CoreManagedConfigs;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.YamlValues;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

@Data
public class PunishGuiConfig {
    private static final String SECTION = "punish_gui";
    private static final String MENU = "punish";
    private final Map<Integer, PunishSlotConfig> slots = new HashMap<>();

    @Data @NoArgsConstructor
    public static class PunishSlotConfig {
        private @Nullable String item;
        private @Nullable List<String> description;
        private @Nullable Integer ordinal;
        private int slotNumber;
        private boolean enabled = false;
    }

    public static PunishGuiConfig read(Path dataDirectory, PluginLogger logger) {
        Map<?, ?> section = GuiSections.configured(dataDirectory, CoreManagedConfigs.PUNISH_GUI, SECTION);
        if (section == null) {
            logger.debug("No punish_gui section found, using defaults");
            return createDefault();
        }
        PunishGuiConfig config = parse(section, logger::warning);
        logger.debug("Loaded " + config.slots.size() + " punishment slots from config");
        return config;
    }

    public static PunishGuiConfig createDefault() {
        return parse(GuiSections.packaged(CoreManagedConfigs.PUNISH_GUI, SECTION), problem -> {
            throw new IllegalStateException("The packaged punish_gui.yml is invalid: " + problem);
        });
    }

    private static PunishGuiConfig parse(Map<?, ?> section, Consumer<String> problems) {
        PunishGuiConfig config = new PunishGuiConfig();
        config.slots.putAll(GuiSlots.<PunishSlotConfig>parse(section, Collections.<String>emptySet(), MENU,
                (slotNumber, settings) -> parseSlot(slotNumber, settings, problems), problems));
        return config;
    }

    private static @Nullable PunishSlotConfig parseSlot(int slotNumber, Map<String, Object> settings, Consumer<String> problems) {
        PunishSlotConfig config = new PunishSlotConfig();
        config.setSlotNumber(slotNumber);
        config.setEnabled(YamlValues.coerceBoolean(settings.get("enabled"), config.isEnabled()));
        Object item = settings.get("item");
        if (item != null) config.setItem(String.valueOf(item));
        Object ordinal = settings.get("ordinal");
        if (ordinal != null) {
            config.setOrdinal(YamlValues.coerceInt(ordinal));
            if (config.getOrdinal() == null) {
                problems.accept(MENU + " GUI slot " + slotNumber + ": ordinal '" + ordinal + "' is not a number");
                return null;
            }
        }
        if (settings.containsKey("description")) config.setDescription(YamlValues.coerceStringList(settings.get("description")));
        return config;
    }

    public @Nullable PunishSlotConfig getSlot(int slotNumber) {
        return slots.get(slotNumber);
    }
}
