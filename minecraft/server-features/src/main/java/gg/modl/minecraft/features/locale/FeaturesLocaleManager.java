package gg.modl.minecraft.features.locale;

import gg.modl.minecraft.core.PluginConfiguration;
import gg.modl.minecraft.core.config.RuntimeConfigSource;
import gg.modl.minecraft.core.locale.ConfiguredLocale;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;

import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.function.UnaryOperator;

public class FeaturesLocaleManager {
    private static final String SECTION = "server_features.";

    private final UnaryOperator<LocaleManager> reloader;
    private volatile LocaleManager messages;

    public FeaturesLocaleManager(LocaleManager shared) {
        this(shared, current -> {
            current.reloadLocale();
            return current;
        });
    }

    private FeaturesLocaleManager(LocaleManager messages, UnaryOperator<LocaleManager> reloader) {
        this.messages = messages;
        this.reloader = reloader;
    }

    public static FeaturesLocaleManager forDataFolder(Path dataFolder, PluginLogger logger) {
        return new FeaturesLocaleManager(load(dataFolder, logger), previous -> load(dataFolder, logger));
    }

    public LocaleManager loadReplacement() {
        return reloader.apply(messages);
    }

    public void use(LocaleManager next) {
        messages = next;
    }

    public String getMessage(String key, Map<String, String> placeholders) {
        return messages.getMessage(SECTION + key, placeholders);
    }

    public String getMessageWithPlayerText(String key, Map<String, String> placeholders, Map<String, String> playerText) {
        return messages.getMessageWithPlayerText(SECTION + key, placeholders, playerText);
    }

    public ChatText text(String key, Map<String, String> values) {
        return messages.text(SECTION + key, values);
    }

    public ChatText text(String key) {
        return text(key, Collections.<String, String>emptyMap());
    }

    public ChatText textWithPlayerText(String key, Map<String, String> placeholders, Map<String, String> playerText) {
        return messages.textWithPlayerText(SECTION + key, placeholders, playerText);
    }

    public String getMessage(String key) {
        return getMessage(key, Collections.<String, String>emptyMap());
    }

    public String colorize(String text) {
        return ChatText.fromMarkup(text).legacyText();
    }

    public String render(String template, Map<String, String> values) {
        return ChatText.fromMarkup(template, values).legacyText();
    }

    private static LocaleManager load(Path dataFolder, PluginLogger logger) {
        LocaleManager loaded = ConfiguredLocale.load(dataFolder,
            PluginConfiguration.configuredLocale(RuntimeConfigSource.load(dataFolder, logger), logger), logger);
        loaded.setMissingKeyReporter(logger::warning);
        return loaded;
    }
}
