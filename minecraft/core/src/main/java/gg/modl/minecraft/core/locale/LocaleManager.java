package gg.modl.minecraft.core.locale;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.config.PackagedConfig;
import gg.modl.minecraft.core.config.UnreadableConfigFile;
import gg.modl.minecraft.core.config.YamlFiles;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.MarkupTemplate;
import gg.modl.minecraft.core.util.DateFormatter;
import gg.modl.minecraft.core.util.StringUtil;
import gg.modl.minecraft.core.util.YamlMergeUtil;
import org.jspecify.annotations.Nullable;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static gg.modl.minecraft.core.util.Java8Collections.listOf;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public class LocaleManager {
    private static final Pattern EXCEPTION_PREFIX_PATTERN = Pattern.compile("^[a-zA-Z0-9_.]+Exception: .+");
    private static final Pattern JAVA_PREFIX_PATTERN = Pattern.compile("^java\\.[a-zA-Z0-9_.]+: .+");
    private static final Pattern LOCALE_PATH_PATTERN = Pattern.compile("^[a-z_]+(\\.[a-z_]+)+$");
    private static final Pattern NULL_WORD_PATTERN = Pattern.compile("\\bnull\\b");
    private static final Pattern COMMAND_NAME_PATTERN = Pattern.compile("\\{command_([a-z_]+)}");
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
    private final Map<String, MarkupTemplate> templates = new ConcurrentHashMap<>();
    private final @Nullable Path overrideFile;
    private final Consumer<String> warnings;
    private volatile UnaryOperator<String> commandNames = UnaryOperator.identity();
    private volatile DateFormatter dateFormatter = DateFormatter.defaults();

    public LocaleManager(String locale, @Nullable Path overrideFile, Consumer<String> warnings) {
        this(locale, overrideFile, warnings, LocaleManager::composeMessages);
    }

    private LocaleManager(String locale, @Nullable Path overrideFile, Consumer<String> warnings,
                          Function<LocaleManager, Map<String, Object>> firstMessages) {
        this.currentLocale = locale;
        this.overrideFile = overrideFile;
        this.warnings = warnings;
        this.configValues = new HashMap<>();
        this.resolver = new YamlMessageResolver();
        publishMessages(firstMessages.apply(this));
    }

    public LocaleManager(String locale, @Nullable Path overrideFile) {
        this(locale, overrideFile, warning -> {});
    }

    public LocaleManager(String locale) {
        this(locale, null);
    }

    public LocaleManager() {
        this(DEFAULT_LOCALE);
    }

    static LocaleManager bundledUntilReload(String locale, Path overrideFile, Consumer<String> warnings) {
        return new LocaleManager(locale, overrideFile, warnings, LocaleManager::readBundledMessages);
    }

    public static boolean isBundled(String locale) {
        return LocaleManager.class.getResource(bundledResource(locale)) != null;
    }

    public static String bundledResource(String locale) {
        return locale + ".yml";
    }

    public void setConfigValues(@Nullable Map<String, Object> config) {
        this.configValues = config != null ? config : new HashMap<>();
        templates.clear();
    }

    public void setCommandNames(UnaryOperator<String> nameOf) {
        this.commandNames = nameOf;
        templates.clear();
    }

    private void publishMessages(Map<String, Object> composedMessages) {
        this.messages = composedMessages;
        templates.clear();
        reportedMissingKeys.clear();
    }

    private Map<String, Object> composeMessages() {
        Map<String, Object> composed = readBundledMessages();
        Path localeFile = overrideFile;
        if (localeFile == null) return composed;
        return YamlMergeUtil.deepMerge(composed, readOverrides(localeFile), key -> warnings.accept(key + " in " + localeFile
                + " has the wrong form (a section where a text belongs, or the reverse); using the bundled text."));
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

    @SuppressWarnings("unchecked")
    private static Map<String, Object> readOverrides(Path localeFile) {
        Object overrides = YamlFiles.read(localeFile);
        if (overrides == null) return mapOf();
        if (overrides instanceof Map) return (Map<String, Object>) overrides;
        throw UnreadableConfigFile.invalidValue(String.valueOf(localeFile.getFileName()), "the texts must be a section");
    }

    public ChatText text(String path) {
        return text(path, mapOf());
    }

    public ChatText text(String path, Map<String, ?> values) {
        String template = textOf(resolveValue(path));
        if (template != null) return render(template, values);
        return ChatText.fromMarkup(reportMissing(MISSING_MESSAGE_PREFIX, path));
    }

    public ChatText verbatim(String path) {
        String literal = textOf(resolveValue(path));
        if (literal != null) return ChatText.literal(StringUtil.unescapeNewlines(literal));
        return ChatText.fromMarkup(reportMissing(MISSING_MESSAGE_PREFIX, path));
    }

    public ChatText yesNo(boolean value) {
        return text(value ? "general.answer_yes" : "general.answer_no");
    }

    private ChatText render(String template, Map<String, ?> values) {
        return templates.computeIfAbsent(template,
                raw -> MarkupTemplate.parse(withCommandNames(StringUtil.unescapeNewlines(raw)))).render(values);
    }

    private String withCommandNames(String template) {
        Matcher placeholder = COMMAND_NAME_PATTERN.matcher(template);
        StringBuilder named = new StringBuilder();
        int copied = 0;
        while (placeholder.find()) {
            named.append(template, copied, placeholder.start()).append(commandNames.apply(placeholder.group(1)));
            copied = placeholder.end();
        }
        return named.append(template, copied, template.length()).toString();
    }

    private String reportMissing(String markerPrefix, String path) {
        if (reportedMissingKeys.add(path)) {
            warnings.accept("Missing locale key '" + path + "' in locale '" + currentLocale + "'");
        }
        return markerPrefix + path;
    }

    public boolean hasMessage(String path) {
        return textOf(resolveValue(path)) != null;
    }

    public boolean hasMessageList(String path) {
        return linesOf(resolver.lookup(messages, path)) != null;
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

    public List<ChatText> textLines(String path) {
        return textLines(path, mapOf());
    }

    public List<ChatText> textLines(String path, Map<String, ?> values) {
        List<String> lines = linesOf(resolver.lookup(messages, path));
        if (lines != null) {
            return lines.stream()
                    .map(line -> render(line, values))
                    .collect(Collectors.toList());
        }
        return listOf(ChatText.fromMarkup(reportMissing(MISSING_LIST_PREFIX, path)));
    }

    private @Nullable ChatText joinedLines(String path, Map<String, ?> variables) {
        String template = textOf(resolver.lookup(messages, path));
        return template != null ? render(template, variables) : null;
    }

    private static @Nullable String textOf(@Nullable Object value) {
        if (value instanceof List<?>) return String.join("\n", lineTexts((List<?>) value));
        return value == null || value instanceof Map ? null : String.valueOf(value);
    }

    private static @Nullable List<String> linesOf(@Nullable Object value) {
        if (value instanceof List<?>) return lineTexts((List<?>) value);
        String text = textOf(value);
        return text == null ? null : Arrays.asList(StringUtil.unescapeNewlines(text).split("\n", -1));
    }

    private static List<String> lineTexts(List<?> items) {
        List<String> lines = new ArrayList<>(items.size());
        for (Object item : items) lines.add(item == null ? "" : String.valueOf(item));
        return lines;
    }

    public ChatText renderedReason(@Nullable String reason) {
        return givenReason(reason).map(ChatText::value).orElseGet(this::defaultReason);
    }

    private ChatText defaultReason() {
        return text("config.default_reason");
    }

    private static Optional<String> givenReason(@Nullable String reason) {
        return Optional.ofNullable(reason).filter(given -> !given.trim().isEmpty());
    }

    public ChatText getPunishmentMessage(String path, Map<String, ?> variables) {
        Map<String, Object> allVariables = new HashMap<>(variables);
        allVariables.putIfAbsent("default_reason", defaultReason());

        return text(path, allVariables);
    }

    public PunishmentMessageBuilder punishment() {
        return new PunishmentMessageBuilder(this);
    }

    public ChatText publicNotification(SimplePunishment punishment, Map<String, ?> variables) {
        String path = typeNotificationPath(punishment, "public_notification");
        if (hasMessage(path)) return text(path, variables);
        return text("punishments.public_notification." + categorySuffix(punishment), variables);
    }

    public ChatText playerNotification(Map<String, ?> baseVariables, SimplePunishment punishment, PunishmentMessageContext context) {
        Map<String, Object> variables = new HashMap<>(baseVariables);
        variables.put("target", text("punishment_words.you"));
        variables.put("tense", getTenseForContext(context));
        variables.put("tense2", getTense2ForContext(context));
        variables.put("temp", punishment.isPermanent() ? getTempPermanent() : getTempTemporary());
        variables.put("duration_formatted", getDurationFormatted(punishment, getPunishmentTypeWord(punishment)));
        variables.put("mute_duration_formatted", getMuteDurationFormatted(punishment));

        variables.put("issued", formatIssuedDate(punishment));
        String playerDesc = punishment.getPlayerDescription();
        variables.put("player_description", playerDesc != null ? playerDesc : "");

        String issuer = punishment.getIssuerName();
        variables.put("issuer", issuer != null ? issuer : staffWord());

        variables.put("will_expire", getWillExpireMessage(punishment));
        variables.put("channels", muteChannels(punishment.mutesChat(), punishment.mutesVoice()));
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

    private ChatText formatIssuedDate(SimplePunishment punishment) {
        return formatDate(punishment.getIssuedInstant());
    }

    private ChatText getWillExpireMessage(SimplePunishment punishment) {
        long timeLeft = remainingMillis(punishment);
        if (timeLeft <= 0) return ChatText.empty();

        return formatExpiryTemplate("punishment_words.will_expire", getPunishmentTypeWord(punishment), timeLeft);
    }

    public ChatText muteChannels(boolean chat, boolean voice) {
        if (chat && voice) return text("mute.channels.both");
        return text(voice ? "mute.channels.voice" : "mute.channels.chat");
    }

    public ChatText getForDurationSuffix(SimplePunishment punishment) {
        long timeLeft = remainingMillis(punishment);
        if (timeLeft <= 0) return ChatText.empty();

        return formatExpiryTemplate("punishment_words.for_duration", null, timeLeft);
    }

    private ChatText getPunishmentTypeWord(SimplePunishment punishment) {
        if (punishment.isBan()) return text("punishment_words.type_ban");
        if (punishment.isMute()) return text("punishment_words.type_mute");
        return text("punishment_words.type_punishment");
    }

    private ChatText getTenseForContext(PunishmentMessageContext context) {
        if (context == PunishmentMessageContext.SYNC || context == PunishmentMessageContext.CHAT) {
            return text("punishment_words.tense_active");
        }
        return text("punishment_words.tense_default");
    }

    private ChatText getTense2ForContext(PunishmentMessageContext context) {
        if (context == PunishmentMessageContext.SYNC || context == PunishmentMessageContext.CHAT) {
            return text("punishment_words.tense2_active");
        }
        return text("punishment_words.tense2_default");
    }

    private ChatText getTempTemporary() {
        return text("punishment_words.temporarily");
    }

    private ChatText getTempPermanent() {
        return text("punishment_words.permanently");
    }

    private ChatText formatExpiryTemplate(String path, @Nullable ChatText type, long timeLeftMillis) {
        Map<String, Object> variables = new HashMap<>();
        if (type != null) variables.put("type", type);
        variables.put("duration", formatSpan(timeLeftMillis));
        return text(path, variables);
    }

    private long remainingMillis(SimplePunishment punishment) {
        if (punishment.isPermanent()) return 0;
        Long expiration = punishment.getExpiration();
        if (expiration == null) return 0;
        return expiration - System.currentTimeMillis();
    }

    private ChatText getDurationFormatted(SimplePunishment punishment, ChatText punishmentType) {
        long timeLeft = remainingMillis(punishment);
        if (timeLeft <= 0) return ChatText.empty();
        return formatExpiryTemplate("punishment_words.duration_formatted", punishmentType, timeLeft);
    }

    private ChatText getMuteDurationFormatted(SimplePunishment punishment) {
        long timeLeft = remainingMillis(punishment);
        if (timeLeft <= 0) return ChatText.empty();
        return formatExpiryTemplate("punishment_words.mute_duration_formatted", null, timeLeft);
    }

    public ChatText permanentDurationWord() {
        Object configuredOverride = resolver.lookup(configValues, "duration_format.permanent");
        if (configuredOverride instanceof String) return render((String) configuredOverride, mapOf());
        return text("punishment_words.duration_permanent");
    }

    public ChatText unknownWord() {
        return text("general.unknown");
    }

    public ChatText staffWord() {
        return text("general.staff");
    }

    public ChatText consoleWord() {
        return text("general.console");
    }

    public Object orUnknown(@Nullable String value) {
        return value != null ? value : unknownWord();
    }

    public ChatText formatDuration(long durationMs) {
        return durationMs <= 0 ? permanentDurationWord() : formatSpan(durationMs);
    }

    public ChatText formatSpan(long millis) {
        long totalSeconds = millis <= 0 ? 0 : millis / 1000 + (millis % 1000 == 0 ? 0 : 1);
        long days = TimeUnit.SECONDS.toDays(totalSeconds);
        long hours = TimeUnit.SECONDS.toHours(totalSeconds) % 24;
        long minutes = TimeUnit.SECONDS.toMinutes(totalSeconds) % 60;
        long seconds = totalSeconds % 60;

        List<ChatText> parts = new ArrayList<>();
        if (days > 0) parts.add(durationUnit("days", days));
        if (hours > 0) parts.add(durationUnit("hours", hours));
        if (minutes > 0) parts.add(durationUnit("minutes", minutes));
        if (parts.isEmpty()) parts.add(durationUnit("seconds", seconds));
        ChatText span = parts.get(0);
        for (int index = 1; index < parts.size(); index++) span = span.append(ChatText.literal(" ")).append(parts.get(index));
        return span;
    }

    private ChatText durationUnit(String unit, long amount) {
        return text("config.duration_format." + unit, mapOf(unit, String.valueOf(amount)));
    }

    public void applyDateFormat(DateFormatter formatter) {
        this.dateFormatter = formatter;
    }

    public ChatText formatDate(@Nullable Instant date) {
        return date == null ? unknownWord() : ChatText.literal(dateFormatter.format(date));
    }

    public static class PunishmentMessageBuilder {
        private final LocaleManager localeManager;
        private final Map<String, Object> variables;

        public PunishmentMessageBuilder(LocaleManager localeManager) {
            this.localeManager = localeManager;
            this.variables = new HashMap<>();
        }

        public PunishmentMessageBuilder target(String target) {
            variables.put("target", target);
            return this;
        }

        public PunishmentMessageBuilder type(ChatText type) {
            variables.put("type", type);
            variables.put("punishment_type", type);
            return this;
        }

        public PunishmentMessageBuilder duration(long durationMs) {
            ChatText formattedDuration = localeManager.formatDuration(durationMs);
            variables.put("duration", formattedDuration);
            variables.put("for_duration", localeManager.text("punishment_words.for_duration", mapOf("duration", formattedDuration)));
            return this;
        }

        public PunishmentMessageBuilder punishmentId(String punishmentId) {
            variables.put("id", punishmentId);
            return this;
        }

        public ChatText get(String path) {
            return localeManager.getPunishmentMessage(path, variables);
        }
    }

    public void reloadLocale() {
        publishMessages(composeMessages());
    }

    public ChatText sanitizeErrorMessage(@Nullable String errorMessage) {
        if (errorMessage == null || errorMessage.isEmpty()) return text("messages.unknown_error");

        String unwrapped = errorMessage;
        while (EXCEPTION_PREFIX_PATTERN.matcher(unwrapped).matches()) {
            unwrapped = unwrapped.substring(unwrapped.indexOf(": ") + 2);
        }
        while (JAVA_PREFIX_PATTERN.matcher(unwrapped).matches()) {
            unwrapped = unwrapped.substring(unwrapped.indexOf(": ") + 2);
        }

        if (unwrapped.equalsIgnoreCase("Player not found")) return text("general.player_not_found");
        if (unwrapped.contains("Missing locale:") || LOCALE_PATH_PATTERN.matcher(unwrapped).matches()) return text("messages.unknown_error");

        String cleaned = unwrapped.replaceAll("[\u00a7&][0-9a-fk-or]", "");
        if (cleaned.contains("Exception") || cleaned.contains("java.") || NULL_WORD_PATTERN.matcher(cleaned).find()) return text("messages.unknown_error");

        return ChatText.value(cleaned);
    }
}
