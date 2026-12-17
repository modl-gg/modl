package gg.modl.minecraft.core.locale;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.config.PackagedConfig;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.DateFormatter;
import gg.modl.minecraft.core.util.StringUtil;
import gg.modl.minecraft.core.util.YamlMergeUtil;
import lombok.Setter;
import org.jspecify.annotations.Nullable;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static gg.modl.minecraft.core.util.Java8Collections.listOf;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public class LocaleManager {
    private static final Pattern EXCEPTION_PREFIX_PATTERN = Pattern.compile("^[a-zA-Z0-9_.]+Exception: .+");
    private static final Pattern JAVA_PREFIX_PATTERN = Pattern.compile("^java\\.[a-zA-Z0-9_.]+: .+");
    private static final Pattern LOCALE_PATH_PATTERN = Pattern.compile("^[a-z_]+(\\.[a-z_]+)+$");
    private static final Pattern NULL_WORD_PATTERN = Pattern.compile("\\bnull\\b");
    private static final String DEFAULT_LOCALE = "en_US";

    private static final String CONFIG_PREFIX = "config.";
    private static final String LOCALE_CONFIG_SECTION = "locale_config";
    private static final String MISSING_MESSAGE_PREFIX = "&cMissing locale: ";
    private static final String MISSING_LIST_PREFIX = "&cMissing locale list: ";

    private volatile Map<String, Object> messages;
    private Map<String, Object> configValues;
    private final String currentLocale;
    private final YamlMessageResolver resolver;
    private final Set<String> reportedMissingKeys = ConcurrentHashMap.newKeySet();
    private final @Nullable Path overrideFile;
    @Setter private @Nullable Consumer<String> missingKeyReporter;
    private volatile DateFormatter dateFormatter = DateFormatter.defaults();

    public LocaleManager(String locale, @Nullable Path overrideFile) {
        this.currentLocale = locale;
        this.overrideFile = overrideFile;
        this.configValues = new HashMap<>();
        this.resolver = new YamlMessageResolver();
        publishMessages(composeMessages());
    }

    public LocaleManager(String locale) {
        this(locale, null);
    }

    public LocaleManager() {
        this(DEFAULT_LOCALE);
    }

    public static boolean isBundled(String locale) {
        return LocaleManager.class.getResource(bundledResource(locale)) != null;
    }

    private static String bundledResource(String locale) {
        return "/locale/" + locale + ".yml";
    }

    public void setConfigValues(@Nullable Map<String, Object> config) {
        this.configValues = config != null ? config : new HashMap<>();
    }

    private void publishMessages(Map<String, Object> composedMessages) {
        this.messages = composedMessages;
        reportedMissingKeys.clear();
    }

    private Map<String, Object> composeMessages() {
        Map<String, Object> composed = readBundledMessages();
        Map<String, Object> overrides = readExternalMessages();
        return overrides != null ? YamlMergeUtil.deepMerge(composed, overrides) : composed;
    }

    private Map<String, Object> readBundledMessages() {
        String resourcePath = bundledResource(currentLocale);
        try (InputStream resourceStream = LocaleManager.class.getResourceAsStream(resourcePath)) {
            if (resourceStream == null) throw new RuntimeException("Locale file not found: " + resourcePath);
            Map<String, Object> bundled = new Yaml().load(resourceStream);
            return bundled != null ? bundled : new HashMap<String, Object>();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Failed to load locale: " + currentLocale, e);
        }
    }

    private @Nullable Map<String, Object> readExternalMessages() {
        Path localeFile = overrideFile;
        if (localeFile == null || !Files.exists(localeFile)) return null;
        try (InputStream is = Files.newInputStream(localeFile)) {
            return new Yaml().load(is);
        } catch (Exception e) {
            throw new RuntimeException("Failed to load locale from file: " + localeFile, e);
        }
    }

    public String getMessage(String path) {
        return getMessage(path, mapOf());
    }

    public String getMessage(String path, Map<String, String> placeholders) {
        return text(path, placeholders).legacyText();
    }

    public ChatText text(String path) {
        return text(path, mapOf());
    }

    public ChatText text(String path, Map<String, String> values) {
        Object value = resolveValue(path);
        if (value instanceof String) return render((String) value, values);
        return ChatText.fromMarkup(reportMissing(MISSING_MESSAGE_PREFIX, path));
    }

    public ChatText textWithPlayerText(String path, Map<String, String> placeholders, Map<String, String> playerText) {
        return text(path, merged(placeholders, PlayerText.plainValues(playerText)));
    }

    public String getMessageWithRawValues(String path, Map<String, String> rawValues) {
        return getMessage(path, rawValues);
    }

    public String getMessageWithRawValues(String path, Map<String, String> placeholders, Map<String, String> rawValues) {
        return getMessage(path, merged(placeholders, rawValues));
    }

    public ChatText textWithRawValues(String path, Map<String, String> placeholders, Map<String, String> rawValues) {
        return text(path, merged(placeholders, rawValues));
    }

    public List<String> getMessageListWithRawValues(String path, Map<String, String> placeholders, Map<String, String> rawValues) {
        return getMessageList(path, merged(placeholders, rawValues));
    }

    public String getMessageWithPlayerText(String path, Map<String, String> placeholders, Map<String, String> playerText) {
        return textWithPlayerText(path, placeholders, playerText).legacyText();
    }

    public List<String> getMessageListWithPlayerText(String path, Map<String, String> placeholders, Map<String, String> playerText) {
        return getMessageList(path, merged(placeholders, PlayerText.plainValues(playerText)));
    }

    private static ChatText render(String template, Map<String, String> values) {
        return ChatText.fromMarkup(StringUtil.unescapeNewlines(template), values);
    }

    private static Map<String, String> merged(Map<String, String> first, Map<String, String> second) {
        if (second.isEmpty()) return first;
        if (first.isEmpty()) return second;
        Map<String, String> merged = new HashMap<>(first);
        merged.putAll(second);
        return merged;
    }

    private String reportMissing(String markerPrefix, String path) {
        Consumer<String> reporter = missingKeyReporter;
        if (reportedMissingKeys.add(path) && reporter != null) {
            reporter.accept("Missing locale key '" + path + "' in locale '" + currentLocale + "'");
        }
        return markerPrefix + path;
    }

    public boolean hasMessage(String path) {
        return resolveValue(path) instanceof String;
    }

    public boolean hasMessageList(String path) {
        return resolver.lookup(messages, path) instanceof List;
    }

    private @Nullable Object resolveValue(String path) {
        if (path.startsWith(CONFIG_PREFIX)) {
            String configPath = path.substring(CONFIG_PREFIX.length());
            Object value = resolver.lookup(configValues, configPath);
            if (value == null) value = resolver.lookup(PackagedConfig.section(LOCALE_CONFIG_SECTION), configPath);
            return value != null ? value : resolver.lookup(messages, path);
        }
        return resolver.lookup(messages, path);
    }

    @SuppressWarnings("unchecked")
    public List<String> getMessageList(String path) {
        return getMessageList(path, mapOf());
    }

    @SuppressWarnings("unchecked")
    public List<String> getMessageList(String path, Map<String, String> placeholders) {
        Object value = resolver.lookup(messages, path);
        if (value instanceof List) {
            List<String> list = (List<String>) value;
            return list.stream()
                    .map(line -> render(line, placeholders).legacyText())
                    .collect(Collectors.toList());
        }
        return listOf(colorize(reportMissing(MISSING_LIST_PREFIX, path)));
    }

    private @Nullable ChatText joinedLines(String path, Map<String, String> variables) {
        Object value = resolver.lookup(messages, path);
        if (value instanceof List<?>) {
            @SuppressWarnings("unchecked")
            List<String> lines = (List<String>) value;
            return render(String.join("\n", lines), variables);
        }
        if (value instanceof String) return text(path, variables);
        return null;
    }

    private String colorize(String message) {
        return ChatText.fromMarkup(message).legacyText();
    }

    public String reasonOrDefault(@Nullable String reason) {
        return givenReason(reason).orElseGet(this::defaultReason);
    }

    public String renderedReason(@Nullable String reason) {
        return givenReason(reason).map(PlayerText::plain).orElseGet(this::defaultReason);
    }

    private String defaultReason() {
        return getMessage("config.default_reason");
    }

    private static Optional<String> givenReason(@Nullable String reason) {
        return Optional.ofNullable(reason).filter(given -> !given.trim().isEmpty());
    }

    public String getPunishmentMessage(String path, Map<String, String> variables) {
        Map<String, String> allVariables = new HashMap<>(variables);
        allVariables.putIfAbsent("default_reason", getMessage("config.default_reason"));

        return getMessage(path, allVariables);
    }

    public PunishmentMessageBuilder punishment() {
        return new PunishmentMessageBuilder(this);
    }

    public String getPublicNotificationMessage(SimplePunishment punishment, Map<String, String> variables) {
        return publicNotification(punishment, variables).legacyText();
    }

    public ChatText publicNotification(SimplePunishment punishment, Map<String, String> variables) {
        String path = typeNotificationPath(punishment, "public_notification");
        if (hasMessage(path)) return text(path, variables);
        return text("punishments.public_notification." + categorySuffix(punishment), variables);
    }

    public String getPlayerNotificationMessage(Map<String, String> baseVariables, SimplePunishment punishment, PunishmentMessageContext context) {
        return playerNotification(baseVariables, punishment, context).legacyText();
    }

    public ChatText playerNotification(Map<String, String> baseVariables, SimplePunishment punishment, PunishmentMessageContext context) {
        Map<String, String> variables = new HashMap<>(baseVariables);
        variables.put("target", word("punishment_words.you"));
        variables.put("tense", getTenseForContext(context));
        variables.put("tense2", getTense2ForContext(context));
        variables.put("temp", punishment.isPermanent() ? getTempPermanent() : getTempTemporary());
        variables.put("duration_formatted", getDurationFormatted(punishment, getPunishmentTypeWord(punishment)));
        variables.put("mute_duration_formatted", getMuteDurationFormatted(punishment));

        variables.put("issued", formatIssuedDate(punishment));
        String playerDesc = punishment.getPlayerDescription();
        variables.put("player_description", playerDesc != null ? playerDesc : "");

        String issuer = punishment.getIssuerName();
        variables.put("issuer", issuer != null ? issuer : getStaffWord());

        variables.put("will_expire", getWillExpireMessage(punishment));
        ChatText typeTemplate = joinedLines(typeNotificationPath(punishment, "player_notification"), variables);
        if (typeTemplate != null) return typeTemplate;
        ChatText categoryTemplate = joinedLines("punishments.player_notification." + categorySuffix(punishment), variables);
        return categoryTemplate != null ? categoryTemplate : text("punishments.player_notification.default", variables);
    }

    private static String typeNotificationPath(SimplePunishment punishment, String notification) {
        return "punishment_types.ordinal_" + punishment.getOrdinal() + "." + notification;
    }

    private static String categorySuffix(SimplePunishment punishment) {
        if (punishment.isBan()) return "ban_default";
        if (punishment.isMute()) return "mute_default";
        if (punishment.isKick()) return "kick_default";
        return "default";
    }

    private String formatIssuedDate(SimplePunishment punishment) {
        return formatDate(punishment.getIssuedInstant());
    }

    private String getWillExpireMessage(SimplePunishment punishment) {
        long timeLeft = remainingMillis(punishment);
        if (timeLeft <= 0) return "";

        return formatExpiryTemplate("punishment_words.will_expire", getPunishmentTypeWord(punishment), timeLeft);
    }

    public String getForDurationSuffix(SimplePunishment punishment) {
        long timeLeft = remainingMillis(punishment);
        if (timeLeft <= 0) return "";

        return formatExpiryTemplate("punishment_words.for_duration", null, timeLeft);
    }

    private String getPunishmentTypeWord(SimplePunishment punishment) {
        if (punishment.isBan()) return word("punishment_words.type_ban");
        if (punishment.isMute()) return word("punishment_words.type_mute");
        return word("punishment_words.type_punishment");
    }

    private String getTenseForContext(PunishmentMessageContext context) {
        if (context == PunishmentMessageContext.SYNC || context == PunishmentMessageContext.CHAT) {
            return word("punishment_words.tense_active");
        }
        return word("punishment_words.tense_default");
    }

    private String getTense2ForContext(PunishmentMessageContext context) {
        if (context == PunishmentMessageContext.SYNC || context == PunishmentMessageContext.CHAT) {
            return word("punishment_words.tense2_active");
        }
        return word("punishment_words.tense2_default");
    }

    private String getTempTemporary() {
        return word("punishment_words.temporarily");
    }

    private String getTempPermanent() {
        return word("punishment_words.permanently");
    }

    public String getPlainText(String path) {
        Object value = resolver.lookup(messages, path);
        if (value instanceof String) return StringUtil.unescapeNewlines((String) value);
        return reportMissing(MISSING_MESSAGE_PREFIX, path);
    }

    private String renderFragment(String path, Map<String, String> variables) {
        return getMessage(path, variables);
    }

    private String word(String path) {
        return getMessage(path);
    }

    private String formatExpiryTemplate(String path, @Nullable String type, long timeLeftMillis) {
        Map<String, String> variables = new HashMap<>();
        if (type != null) variables.put("type", type);
        variables.put("duration", formatSpan(timeLeftMillis));
        return renderFragment(path, variables);
    }

    private long remainingMillis(SimplePunishment punishment) {
        if (punishment.isPermanent()) return 0;
        Long expiration = punishment.getExpiration();
        if (expiration == null) return 0;
        return expiration - System.currentTimeMillis();
    }

    private String getDurationFormatted(SimplePunishment punishment, String punishmentType) {
        long timeLeft = remainingMillis(punishment);
        if (timeLeft <= 0) return "";
        return formatExpiryTemplate("punishment_words.duration_formatted", punishmentType, timeLeft);
    }

    private String getMuteDurationFormatted(SimplePunishment punishment) {
        long timeLeft = remainingMillis(punishment);
        if (timeLeft <= 0) return "";
        return formatExpiryTemplate("punishment_words.mute_duration_formatted", null, timeLeft);
    }

    public String getPermanentDurationWord() {
        Object configuredOverride = resolver.lookup(configValues, "duration_format.permanent");
        if (configuredOverride instanceof String) return render((String) configuredOverride, mapOf()).legacyText();
        return word("punishment_words.duration_permanent");
    }

    public String getUnknownWord() {
        return word("general.unknown");
    }

    public String getStaffWord() {
        return word("general.staff");
    }

    public String getYesNoWord(boolean value) {
        return word(value ? "general.answer_yes" : "general.answer_no");
    }

    public String formatDuration(long durationMs) {
        return durationMs <= 0 ? getPermanentDurationWord() : formatSpan(durationMs);
    }

    public String formatSpan(long millis) {
        long totalSeconds = millis <= 0 ? 0 : millis / 1000 + (millis % 1000 == 0 ? 0 : 1);
        long days = TimeUnit.SECONDS.toDays(totalSeconds);
        long hours = TimeUnit.SECONDS.toHours(totalSeconds) % 24;
        long minutes = TimeUnit.SECONDS.toMinutes(totalSeconds) % 60;
        long seconds = totalSeconds % 60;

        List<String> parts = new ArrayList<>();
        if (days > 0) parts.add(durationUnit("days", days));
        if (hours > 0) parts.add(durationUnit("hours", hours));
        if (minutes > 0) parts.add(durationUnit("minutes", minutes));
        if (parts.isEmpty()) parts.add(durationUnit("seconds", seconds));
        return String.join(" ", parts);
    }

    private String durationUnit(String unit, long amount) {
        return getMessage("config.duration_format." + unit, mapOf(unit, String.valueOf(amount)));
    }

    public void applyDateFormat(DateFormatter formatter) {
        this.dateFormatter = formatter;
    }

    public String formatDate(@Nullable Instant date) {
        return date == null ? getUnknownWord() : dateFormatter.format(date);
    }

    public static class PunishmentMessageBuilder {
        private final LocaleManager localeManager;
        private final Map<String, String> variables;

        public PunishmentMessageBuilder(LocaleManager localeManager) {
            this.localeManager = localeManager;
            this.variables = new HashMap<>();
        }

        public PunishmentMessageBuilder target(String target) {
            variables.put("target", target);
            return this;
        }

        public PunishmentMessageBuilder type(String type) {
            variables.put("type", type);
            variables.put("punishment_type", type);
            return this;
        }

        public PunishmentMessageBuilder duration(long durationMs) {
            String formattedDuration = localeManager.formatDuration(durationMs);
            variables.put("duration", formattedDuration);
            variables.put("for_duration", localeManager.renderFragment("punishment_words.for_duration", mapOf("duration", formattedDuration)));
            return this;
        }

        public PunishmentMessageBuilder punishmentId(String punishmentId) {
            variables.put("id", punishmentId);
            return this;
        }

        public String get(String path) {
            return localeManager.getPunishmentMessage(path, variables);
        }
    }

    public void reloadLocale() {
        publishMessages(composeMessages());
    }

    public String sanitizeErrorMessage(@Nullable String errorMessage) {
        if (errorMessage == null || errorMessage.isEmpty()) return getMessage("messages.unknown_error");

        String unwrapped = errorMessage;
        while (EXCEPTION_PREFIX_PATTERN.matcher(unwrapped).matches()) {
            unwrapped = unwrapped.substring(unwrapped.indexOf(": ") + 2);
        }
        while (JAVA_PREFIX_PATTERN.matcher(unwrapped).matches()) {
            unwrapped = unwrapped.substring(unwrapped.indexOf(": ") + 2);
        }

        if (unwrapped.equalsIgnoreCase("Player not found")) return getMessage("general.player_not_found");
        if (unwrapped.contains("Missing locale:") || LOCALE_PATH_PATTERN.matcher(unwrapped).matches()) return getMessage("messages.unknown_error");

        String cleaned = unwrapped.replaceAll("[\u00a7&][0-9a-fk-or]", "");
        if (cleaned.contains("Exception") || cleaned.contains("java.") || NULL_WORD_PATTERN.matcher(cleaned).find()) return getMessage("messages.unknown_error");

        return cleaned;
    }
}
