package gg.modl.minecraft.core.config.yaml;

import java.util.Arrays;
import java.util.List;

public final class CoreManagedConfigs {
    public static final ManagedConfig CONNECTION = ManagedConfig.of("connection.yml", ConfigSchema.fixed());
    public static final ManagedConfig CONFIG = ManagedConfig.of("config.yml", ConfigSchema.withDynamicSections(
            "live_moderation.private_message_commands", "punishment_type_items_by_ordinal"));
    public static final ManagedConfig PUNISH_GUI = ManagedConfig.of("punish_gui.yml", ConfigSchema.fullyDynamic());
    public static final ManagedConfig REPORT_GUI = ManagedConfig.of("report_gui.yml", ConfigSchema.fullyDynamic());

    private CoreManagedConfigs() {
    }

    public static List<ManagedConfig> guiConfigs() {
        return Arrays.asList(PUNISH_GUI, REPORT_GUI);
    }
}
