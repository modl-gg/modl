package gg.modl.minecraft.core.impl.menus.util;

import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class MenuItems {
    public static final String CLICK_TO_TOGGLE = "menus.common.click_to_toggle";
    private static final Pattern LEGACY_FORMAT = Pattern.compile("(?i)[&\u00a7][0-9a-fk-or]");
    private MenuItems() {}


    public static CirrusItem backButton() {
        return localized(CirrusItemType.RED_BED, "menus.common.back", "menus.common.back_lore").actionHandler("back");
    }

    public static CirrusItem previousPageButton() {
        return named(CirrusItemType.ARROW, "menus.common.previous_page").actionHandler("previousPage");
    }

    public static CirrusItem nextPageButton() {
        return named(CirrusItemType.ARROW, "menus.common.next_page").actionHandler("nextPage");
    }

    public static CirrusItem named(CirrusItemType type, String nameKey) {
        return CirrusItem.of(type, CirrusText.element(locale().text(nameKey)));
    }

    public static CirrusItem localized(CirrusItemType type, String nameKey, String loreKey) {
        return localized(type, nameKey, loreKey, mapOf());
    }

    public static CirrusItem localized(CirrusItemType type, String nameKey, String loreKey, Map<String, String> placeholders) {
        LocaleManager locale = locale();
        return CirrusItem.of(
                type,
                CirrusText.element(locale.text(nameKey, placeholders)),
                lore(locale.textLines(loreKey, placeholders))
        );
    }

    public static CirrusItem playerHead(ChatText title, List<ChatText> loreLines) {
        return CirrusItem.of(
                CirrusItemType.PLAYER_HEAD,
                CirrusText.element(title),
                lore(loreLines)
        );
    }

    public static CirrusItem filterButton(OptionCycle filters, String currentFilter) {
        LocaleManager locale = locale();
        return optionButton(locale, "menus.common.filter",
                optionLore(locale, "menus.common.filter_by_type", filters, currentFilter, "menus.common.cycle_filters"),
                "filter");
    }

    public static CirrusItem filterButton(OptionCycle filters, String currentFilter, String currentStatusFilter, String itemsKey) {
        LocaleManager locale = locale();
        List<ChatText> loreLines = optionLore(locale, "menus.common.filter_by_type", filters, currentFilter, "menus.common.cycle_filters");
        loreLines.add(locale.text("menus.common.status_right_click_toggle",
                statusPlaceholders(locale, !isOpenStatus(currentStatusFilter), itemsKey)));
        return optionButton(locale, "menus.common.filter", loreLines, "filter");
    }

    public static CirrusItem statusToggleButton(String currentStatusFilter, String itemsKey) {
        LocaleManager locale = locale();
        boolean showingOpen = isOpenStatus(currentStatusFilter);
        List<ChatText> loreLines = new ArrayList<>();
        loreLines.add(locale.text("menus.common.status_showing", statusPlaceholders(locale, showingOpen, itemsKey)));
        loreLines.add(ChatText.empty());
        loreLines.add(locale.text("menus.common.status_click_toggle", statusPlaceholders(locale, !showingOpen, itemsKey)));
        return optionButton(locale, "menus.common.filter", loreLines, "filter");
    }

    public static CirrusItem sortButton(OptionCycle sorts, String currentSort) {
        LocaleManager locale = locale();
        return optionButton(locale, "menus.common.sort",
                optionLore(locale, "menus.common.sort_by", sorts, currentSort, "menus.common.cycle_sort"),
                "sort");
    }

    private static CirrusItem optionButton(LocaleManager locale, String titleKey, List<ChatText> loreLines, String actionHandler) {
        return CirrusItem.of(
                CirrusItemType.ANVIL,
                CirrusText.element(locale.text(titleKey)),
                lore(loreLines)
        ).actionHandler(actionHandler);
    }

    private static List<ChatText> optionLore(LocaleManager locale, String headerKey, OptionCycle options,
                                             String currentOption, String hintKey) {
        List<ChatText> loreLines = new ArrayList<>();
        loreLines.add(locale.text(headerKey));
        loreLines.add(ChatText.empty());
        for (String option : options.ids()) {
            String lineKey = option.equalsIgnoreCase(currentOption) ? "menus.common.option_selected" : "menus.common.option_unselected";
            loreLines.add(locale.text(lineKey, mapOf("option", options.label(locale, option))));
        }
        loreLines.add(ChatText.empty());
        loreLines.add(locale.text(hintKey));
        return loreLines;
    }

    private static boolean isOpenStatus(String statusFilter) {
        return "open".equalsIgnoreCase(statusFilter);
    }

    private static Map<String, ChatText> statusPlaceholders(LocaleManager locale, boolean open, String itemsKey) {
        return mapOf(
                "status", locale.text(open ? "menus.common.status_open" : "menus.common.status_closed"),
                "items", locale.text(itemsKey)
        );
    }

    public static ChatText formatDate(@Nullable Instant date) {
        return locale().formatDate(date);
    }

    public static ChatText formatTimeSince(Instant date) {
        return formatDuration(Math.max(0, System.currentTimeMillis() - date.toEpochMilli()));
    }

    public static ChatText formatDuration(@Nullable Long durationMs) {
        if (durationMs == null || durationMs < 0) return locale().text("general.permanent");
        return locale().formatSpan(durationMs);
    }

    public static List<String> wrapText(String text, int wordsPerLine) {
        if (text == null || text.isEmpty())
            return new ArrayList<>();

        String[] words = text.split("\\s+");
        List<String> lines = new ArrayList<>();
        StringBuilder currentLine = new StringBuilder();
        int wordCount = 0;

        for (String word : words) {
            if (wordCount >= wordsPerLine) {
                lines.add(currentLine.toString().trim());
                currentLine = new StringBuilder();
                wordCount = 0;
            }
            currentLine.append(word).append(" ");
            wordCount++;
        }

        if (currentLine.length() > 0) lines.add(currentLine.toString().trim());

        return lines;
    }

    public static List<CirrusChatElement> lore(ChatText... lines) {
        return lore(Arrays.asList(lines));
    }

    @SafeVarargs
    public static List<ChatText> loreSections(List<ChatText>... sections) {
        List<ChatText> lines = new ArrayList<>();
        for (List<ChatText> section : sections) {
            if (isBlank(section)) continue;
            if (!lines.isEmpty()) lines.add(ChatText.empty());
            lines.addAll(section);
        }
        return lines;
    }

    private static boolean isBlank(List<ChatText> section) {
        for (ChatText line : section) {
            if (!isSpacer(line)) return false;
        }
        return true;
    }

    public static List<ChatText> compactSpacers(List<ChatText> lines) {
        List<ChatText> compacted = new ArrayList<>();
        @Nullable ChatText pendingSpacer = null;
        for (ChatText line : lines) {
            if (isSpacer(line)) {
                if (!compacted.isEmpty()) pendingSpacer = line;
                continue;
            }
            if (pendingSpacer != null) compacted.add(pendingSpacer);
            pendingSpacer = null;
            compacted.add(line);
        }
        return compacted;
    }

    public static boolean isSpacer(ChatText line) {
        return line.plainText().trim().isEmpty();
    }

    public static ChatText literal(NamedColor color, String value) {
        return ChatText.literal(value).colored(color);
    }

    public static boolean isBlank(@Nullable Object value) {
        if (value instanceof ChatText) return isSpacer((ChatText) value);
        return value == null || LEGACY_FORMAT.matcher(String.valueOf(value)).replaceAll("").trim().isEmpty();
    }

    public static List<ChatText> renderLore(List<ChatText> template, Map<String, ?> vars) {
        List<ChatText> lines = new ArrayList<>();
        for (ChatText line : template) lines.addAll(line.withValues(vars).lines());
        return lines;
    }

    public static List<CirrusChatElement> lore(List<ChatText> lines) {
        return lines.stream()
                .map(CirrusText::element)
                .collect(Collectors.toList());
    }

    private static LocaleManager locale() {
        return PluginServices.locale();
    }
}
