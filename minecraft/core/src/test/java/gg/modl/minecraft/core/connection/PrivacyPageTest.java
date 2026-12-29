package gg.modl.minecraft.core.connection;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.TextClick;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PrivacyPageTest {
    private static final String PAGE = "https://panel.example.com/privacy/moderation";

    @Test
    void theLinkShowsAndOpensTheProcessingPage() {
        ChatText link = PrivacyPage.link("https://panel.example.com");

        assertEquals(PAGE, link.plainText());
        assertEquals(TextClick.openUrl(PAGE), link.runs().get(0).click());
    }

    @Test
    void aTrailingSlashOfThePanelUrlIsNotDoubled() {
        assertEquals(PAGE, PrivacyPage.link("https://panel.example.com/").plainText());
    }
}
