package gg.modl.minecraft.core.locale;

import gg.modl.minecraft.core.config.UnreadableConfigFile;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Throwables;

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
            return new LocaleManager(locale, override, logger::warning);
        } catch (RuntimeException | LinkageError unreadable) {
            logger.warning("Ignoring " + override + " because it could not be read: " + problemOf(unreadable));
            return LocaleManager.bundledUntilReload(locale, override, logger::warning);
        }
    }

    private static String problemOf(Throwable unreadable) {
        if (unreadable instanceof UnreadableConfigFile) return ((UnreadableConfigFile) unreadable).getProblem();
        return Throwables.describe(unreadable);
    }
}
