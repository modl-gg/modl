package gg.modl.minecraft.core.menu.report;

import gg.modl.minecraft.core.config.ReportGuiConfig.InfoConfig;
import gg.modl.minecraft.core.config.ReportGuiConfig.ReportSlotConfig;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

final class ReportMenuText {
    private static final String CLICK_HINT = "click-hint";

    private static final String CATEGORY_KEY = "messages.report_categories.";
    private static final String CLICK_HINT_KEY = "messages.report_click_hint";
    private static final String INFO_TITLE_KEY = "messages.report_info_title", INFO_LORE_KEY = "messages.report_info_lore";

    private final LocaleManager locale;

    ReportMenuText(LocaleManager locale) {
        this.locale = locale;
    }

    ChatText title(ReportSlotConfig slot) {
        String configured = slot.getTitle();
        if (configured != null) return ChatText.fromLegacy(configured);
        String nameKey = categoryKey(slot, "name");
        if (nameKey != null) return locale.text(nameKey);
        String category = slot.getCategory();
        return category != null ? ChatText.literal(category) : locale.unknownWord();
    }

    List<ChatText> lore(ReportSlotConfig slot) {
        ChatText clickHint = locale.text(CLICK_HINT_KEY);
        List<String> configured = slot.getDescription();
        if (configured != null) {
            Map<String, ChatText> values = mapOf(CLICK_HINT, clickHint);
            return configured.stream()
                    .map(line -> ChatText.fromLegacy(line).withValues(values))
                    .collect(Collectors.toList());
        }
        List<ChatText> lines = new ArrayList<>();
        String descriptionKey = categoryKey(slot, "description");
        if (descriptionKey != null) {
            lines.add(locale.text(descriptionKey));
            lines.add(ChatText.empty());
        }
        lines.add(clickHint);
        return lines;
    }

    ChatText infoTitle(InfoConfig info) {
        String configured = info.getTitle();
        return configured != null ? ChatText.fromLegacy(configured) : locale.text(INFO_TITLE_KEY);
    }

    List<ChatText> infoLore(InfoConfig info) {
        List<String> configured = info.getDescription();
        if (configured == null) return locale.textLines(INFO_LORE_KEY);
        return configured.stream().map(ChatText::fromLegacy).collect(Collectors.toList());
    }

    private @Nullable String categoryKey(ReportSlotConfig slot, String field) {
        String category = slot.getCategory();
        if (category == null) return null;
        String key = CATEGORY_KEY + category + "." + field;
        return locale.hasMessage(key) ? key : null;
    }
}
