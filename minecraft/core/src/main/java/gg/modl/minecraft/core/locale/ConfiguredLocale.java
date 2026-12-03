package gg.modl.minecraft.core.locale;

import gg.modl.minecraft.core.util.PluginLogger;

import java.nio.file.Path;

public final class ConfiguredLocale {
    public static final String FALLBACK_LOCALE = "en_US";
    private static final String LOCALE_DIRECTORY = "locale";
    private static final String LOCALE_SUFFIX = ".yml";

    private ConfiguredLocale() {
    }

    public static LocaleManager load(Path dataDirectory, String configuredLocale, PluginLogger logger) {
        String locale = configuredLocale;
        if (!LocaleManager.isBundled(locale)) {
            logger.warning("Unknown locale " + locale + ", using " + FALLBACK_LOCALE);
            locale = FALLBACK_LOCALE;
        }
        Path override = dataDirectory.resolve(LOCALE_DIRECTORY).resolve(locale + LOCALE_SUFFIX);
        try {
            return new LocaleManager(locale, override);
        } catch (RuntimeException | LinkageError unreadable) {
            logger.warning("Ignoring " + override + " because it could not be read: " + unreadable.getMessage());
            return new LocaleManager(locale);
        }
    }
}
