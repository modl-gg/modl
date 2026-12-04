package gg.modl.minecraft.core.impl.menus;

import gg.modl.minecraft.core.config.ReportGuiConfig.InfoConfig;
import gg.modl.minecraft.core.config.ReportGuiConfig.ReportSlotConfig;
import gg.modl.minecraft.core.locale.LocaleManager;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

final class ReportMenuText {
    static final String CLICK_HINT = "{click-hint}";

    private static final String CATEGORY_KEY = "messages.report_categories.";
    private static final String CLICK_HINT_KEY = "messages.report_click_hint";
    private static final String INFO_TITLE_KEY = "messages.report_info_title", INFO_LORE_KEY = "messages.report_info_lore";

    private final LocaleManager locale;

    ReportMenuText(LocaleManager locale) {
        this.locale = locale;
    }

    String title(ReportSlotConfig slot) {
        String configured = slot.getTitle();
        if (configured != null) return configured;
        String nameKey = categoryKey(slot, "name");
        if (nameKey != null) return locale.getPlainText(nameKey);
        String category = slot.getCategory();
        return category != null ? category : locale.getUnknownWord();
    }

    List<String> lore(ReportSlotConfig slot) {
        String clickHint = locale.getMessage(CLICK_HINT_KEY);
        List<String> configured = slot.getDescription();
        if (configured != null) {
            return configured.stream()
                    .map(line -> line.replace(CLICK_HINT, clickHint))
                    .collect(Collectors.toList());
        }
        List<String> lines = new ArrayList<>();
        String descriptionKey = categoryKey(slot, "description");
        if (descriptionKey != null) {
            lines.add(locale.getMessage(descriptionKey));
            lines.add("");
        }
        lines.add(clickHint);
        return lines;
    }

    String infoTitle(InfoConfig info) {
        String configured = info.getTitle();
        return configured != null ? configured : locale.getMessage(INFO_TITLE_KEY);
    }

    List<String> infoLore(InfoConfig info) {
        List<String> configured = info.getDescription();
        return configured != null ? configured : locale.getMessageList(INFO_LORE_KEY);
    }

    private @Nullable String categoryKey(ReportSlotConfig slot, String field) {
        String category = slot.getCategory();
        if (category == null) return null;
        String key = CATEGORY_KEY + category + "." + field;
        return locale.hasMessage(key) ? key : null;
    }
}
