package gg.modl.minecraft.core.chat.live;

import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.text.TextRun;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatScreeningNoticeTest {
    private static final String PAGE = "https://panel.example.com/privacy/moderation";

    private final FakePlatform platform = new FakePlatform();
    private final ChatScreeningNotice notice = new ChatScreeningNotice(platform,
            new MapLocaleManager().put("live.screening_notice", "Chat is checked. Details: {url}"),
            PanelUrl.of("https://panel.example.com"));

    @Test
    void theNoticeLinksThePageThatExplainsTheChecks() {
        notice.joined(UUID.randomUUID());
        assertTrue(platform.sentTexts().isEmpty());

        notice.apply(LiveSettingsSummary.newBuilder().setScreeningNotice(true).build());

        assertEquals(1, platform.sentTexts().size());
        List<TextRun> runs = platform.lastText().runs();
        TextRun link = runs.get(runs.size() - 1);
        assertEquals(PAGE, link.text());
        assertEquals(TextClick.openUrl(PAGE), link.click());
    }
}
