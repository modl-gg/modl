package gg.modl.backend.livemoderation.outcome;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveOutcomePolicy;
import gg.modl.backend.webhook.DiscordWebhookDelivery;
import gg.modl.backend.webhook.WebhookEvent;
import gg.modl.backend.webhook.WebhookPublisher;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AutomodDigestTest {
    private final LiveModerationSettingsStore settings = mock(LiveModerationSettingsStore.class);
    private final WebhookPublisher publisher = mock(WebhookPublisher.class);
    private final LiveOutcomeNames names = mock(LiveOutcomeNames.class);
    private final PublicUrls urls = mock(PublicUrls.class);
    private final AutomodDigest digest = new AutomodDigest(settings, publisher, names, urls);

    @BeforeEach
    void setUp() {
        when(names.nameOf(anyString())).thenAnswer(call -> "Type " + call.getArgument(0));
        when(urls.staffTicket(any())).thenAnswer(call -> "https://panel.example.com/panel/tickets/" + call.getArgument(0));
        webhook(true);
    }

    @Test
    void episodesAreCountedPerOutcomeAndSentOnce() {
        digest.episodeRecorded("5");
        digest.episodeRecorded("4");
        digest.episodeRecorded("4");

        digest.flush();
        digest.flush();

        verify(publisher).publish(WebhookEvent.AUTOMOD,
            message(AutomodDigest.DIGEST_TITLE, "3 new episodes in the last 10 minutes\nType 4: 2\nType 5: 1"));
        verifyNoMoreInteractions(publisher);
    }

    @Test
    void episodesCountedWhileTheWebhookWasOffAreNotSentLater() {
        webhook(false);
        digest.episodeRecorded("4");
        digest.flush();

        webhook(true);
        digest.flush();

        verifyNoInteractions(publisher);
    }

    @Test
    void aPriorityAlertNamesThePlayerAndLinksItsTicket() {
        digest.priorityAlert(LiveAlertKind.SELF_HARM, "Alex", "lobby", "CHAT-1");

        verify(publisher).publish(WebhookEvent.AUTOMOD, message(AutomodDigest.PRIORITY_TITLE,
            "Type " + LiveAlertKind.SELF_HARM.outcomeTarget() + ": Alex on lobby\nhttps://panel.example.com/panel/tickets/CHAT-1"));
    }

    @Test
    void playerAndServerNamesAreShownAsWritten() {
        digest.priorityAlert(LiveAlertKind.THREATS, "__Al*ex__", "lobby_1", "CHAT_1");
        digest.raid("~~hub~~", 7);

        verify(publisher).publish(WebhookEvent.AUTOMOD, message(AutomodDigest.PRIORITY_TITLE,
            "Type " + LiveAlertKind.THREATS.outcomeTarget() + ": \\_\\_Al\\*ex\\_\\_ on lobby\\_1\nhttps://panel.example.com/panel/tickets/CHAT_1"));
        verify(publisher).publish(WebhookEvent.AUTOMOD, message(AutomodDigest.RAID_TITLE, "7 players on \\~\\~hub\\~\\~"));
    }

    @Test
    void nothingIsSentWhileTheWebhookIsOff() {
        webhook(false);

        digest.priorityAlert(LiveAlertKind.THREATS, "Alex", "lobby", null);
        digest.raid("lobby", 7);

        verifyNoInteractions(publisher);
    }

    private static Map<String, String> message(String title, String description) {
        return Map.of(DiscordWebhookDelivery.AUTOMOD_TITLE, title, DiscordWebhookDelivery.AUTOMOD_DESCRIPTION, description);
    }

    private void webhook(boolean on) {
        when(settings.current()).thenReturn(LiveModerationSettings.DEFAULTS.withOutcomes(
            new LiveOutcomePolicy(List.of(), Set.of(), 50, null, on)));
    }
}
