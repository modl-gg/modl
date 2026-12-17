package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.PluginConfiguration;
import gg.modl.minecraft.core.config.RuntimeConfigSource;
import gg.modl.minecraft.core.locale.ConfiguredLocale;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;

import java.nio.file.Path;
import java.util.Map;

import static gg.modl.minecraft.core.locale.ConfiguredLocale.FALLBACK_LOCALE;

final class BootLocale {
    private final LocaleManager manager;

    private BootLocale(LocaleManager manager) {
        this.manager = manager;
    }

    static BootLocale load(Path dataFolder, PluginLogger logger) {
        return new BootLocale(ConfiguredLocale.load(dataFolder, configuredLocale(dataFolder, logger), logger));
    }

    ChatText message(String key, Map<String, String> placeholders) {
        return manager.text(key, placeholders);
    }

    private static String configuredLocale(Path dataFolder, PluginLogger logger) {
        try {
            return PluginConfiguration.configuredLocale(RuntimeConfigSource.readOrEmpty(dataFolder), logger);
        } catch (RuntimeException | LinkageError unreadable) {
            logger.warning("Could not read the locale from config.yml, using " + FALLBACK_LOCALE + ": " + unreadable.getMessage());
            return FALLBACK_LOCALE;
        }
    }
}
