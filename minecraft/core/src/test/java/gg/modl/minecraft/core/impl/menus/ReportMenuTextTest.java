package gg.modl.minecraft.core.impl.menus;

import gg.modl.minecraft.core.config.ReportGuiConfig;
import gg.modl.minecraft.core.config.ReportGuiConfig.InfoConfig;
import gg.modl.minecraft.core.config.ReportGuiConfig.ReportSlotConfig;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportMenuTextTest {
    private static final List<String> LOCALES = Arrays.asList("de_DE", "en_US", "es_ES", "fr_FR", "hi_IN", "it_IT",
            "ja_JP", "nl_NL", "pt_BR", "ru_RU", "zh_CN");
    private static final String CLICK_HINT_KEY = "messages.report_click_hint";

    @Test
    void aPackagedCategoryShowsTheLocalesNameDescriptionAndClickHint() {
        LocaleManager german = new LocaleManager("de_DE");
        ReportMenuText text = new ReportMenuText(german);
        ReportSlotConfig chatAbuse = ReportGuiConfig.createDefault().getSlot(2);

        assertEquals("Chat-Missbrauch", text.title(chatAbuse).plainText());
        assertEquals(Arrays.asList(german.text("messages.report_categories.chat_abuse.description"), ChatText.empty(),
                german.text(CLICK_HINT_KEY)), text.lore(chatAbuse));
        assertTrue(text.lore(chatAbuse).get(2).plainText().contains("Klicken zum Melden"));
    }

    @Test
    void everyPackagedCategoryIsTranslatedInEveryBundledLocale() {
        for (String localeName : LOCALES) {
            LocaleManager locale = new LocaleManager(localeName);
            for (ReportSlotConfig slot : ReportGuiConfig.createDefault().getSlots().values()) {
                if (!slot.isEnabled()) continue;
                String category = slot.getCategory();
                assertTrue(locale.hasMessage("messages.report_categories." + category + ".name"), localeName + " " + category);
                assertTrue(locale.hasMessage("messages.report_categories." + category + ".description"), localeName + " " + category);
            }
            assertTrue(locale.hasMessage(CLICK_HINT_KEY), localeName);
            assertTrue(locale.hasMessage("messages.report_info_title"), localeName);
            assertTrue(locale.hasMessageList("messages.report_info_lore"), localeName);
        }
    }

    @Test
    void theReportReasonIsTheCategoryNameOfTheServersLocale() {
        ReportSlotConfig cheating = ReportGuiConfig.createDefault().getSlot(5);

        assertEquals("Cheating", new ReportMenuText(new LocaleManager()).title(cheating).plainText());
        assertEquals("Triche", new ReportMenuText(new LocaleManager("fr_FR")).title(cheating).plainText());
    }

    @Test
    void aConfiguredTitleAndDescriptionReplaceTheCategoryText() {
        LocaleManager german = new LocaleManager("de_DE");
        ReportSlotConfig slot = new ReportSlotConfig();
        slot.setCategory("cheating");
        slot.setTitle("Hacking");
        slot.setDescription(Arrays.asList("&7Fly or kill aura", "", "{click-hint}"));

        ReportMenuText text = new ReportMenuText(german);

        assertEquals("Hacking", text.title(slot).plainText());
        assertEquals(Arrays.asList(ChatText.fromLegacy("&7Fly or kill aura"), ChatText.empty(), german.text(CLICK_HINT_KEY)), text.lore(slot));
    }

    @Test
    void aCategoryTheLocaleDoesNotKnowShowsItsNameAndTheClickHint() {
        LocaleManager locale = new LocaleManager();
        ReportSlotConfig slot = new ReportSlotConfig();
        slot.setCategory("griefing");

        ReportMenuText text = new ReportMenuText(locale);

        assertEquals("griefing", text.title(slot).plainText());
        assertEquals(Arrays.asList(locale.text(CLICK_HINT_KEY)), text.lore(slot));
        assertEquals(locale.unknownWord().plainText(), text.title(new ReportSlotConfig()).plainText());
    }

    @Test
    void theInfoItemFollowsTheLocaleUnlessTheFileSetsIt() {
        LocaleManager german = new LocaleManager("de_DE");
        ReportMenuText text = new ReportMenuText(german);
        InfoConfig packaged = ReportGuiConfig.createDefault().getInfoConfig();

        assertEquals(german.text("messages.report_info_title").legacyText(), text.infoTitle(packaged).legacyText());
        assertEquals(german.textLines("messages.report_info_lore"), text.infoLore(packaged));
        assertNotEquals(new LocaleManager().text("messages.report_info_title").legacyText(), text.infoTitle(packaged).legacyText());

        InfoConfig configured = new InfoConfig();
        configured.setTitle("&eTips");
        configured.setDescription(Arrays.asList("&7/report <player>"));
        assertEquals(ChatText.fromLegacy("&eTips"), text.infoTitle(configured));
        assertEquals(Arrays.asList(ChatText.fromLegacy("&7/report <player>")), text.infoLore(configured));
    }
}
