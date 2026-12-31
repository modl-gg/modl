package gg.modl.minecraft.core.sync;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.response.WaitingAppealCode;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.replay.ReplayService;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.ManualScheduledExecutor;
import gg.modl.minecraft.core.support.MapLocaleManager;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;

class AppealCodeMessagesTest {
    private static final WaitingAppealCode MUTE = new WaitingAppealCode("MUTE0001", "K7M2QX"),
            OTHER_MUTE = new WaitingAppealCode("MUTE0002", "W9T4RZ");

    private final UUID player = UUID.randomUUID();
    private final FakePlatform platform = spy(new FakePlatform().register(new AbstractPlayer(player, "Alex", true)));
    private final ReplayService replays = mock(ReplayService.class);
    private final AppealCodeMessages messages = new AppealCodeMessages(platform,
            new PunishmentMessageService(new MapLocaleManager().put("punishments.appeal_code", "Appeal code for #{id}: {code}"),
                    PanelUrl.of("https://panel.example.com")),
            () -> replays, platform.recordingLogger());

    @Test
    void everyCodeIsToldOnceSoonAfterTheJoin() {
        ManualScheduledExecutor scheduler = new ManualScheduledExecutor();

        messages.tellAfterJoin(scheduler, player, Arrays.asList(MUTE, OTHER_MUTE));
        assertTrue(told().isEmpty());
        scheduler.advance(NotificationService.NOTIFICATION_INITIAL_DELAY_MS);

        assertEquals(Arrays.asList("Appeal code for #MUTE0001: K7M2QX", "Appeal code for #MUTE0002: W9T4RZ"), told());
        assertEquals(0, scheduler.queued());
    }

    @Test
    void aCodeIsKeptOutOfReplaysBeforeItIsSentAndNeverLogged() {
        messages.tell(player, Collections.singletonList(MUTE));

        InOrder order = inOrder(replays, platform);
        order.verify(replays).keepOutOfReplays("K7M2QX");
        order.verify(platform).sendMessage(eq(player), any());
        assertTrue(platform.recordingLogger().infos().isEmpty());
        assertTrue(platform.recordingLogger().debugs().isEmpty());
        assertFalse(MUTE.toString().contains("K7M2QX"));
    }

    @Test
    void aPlayerWhoIsNotOnlineIsToldNothing() {
        messages.tell(UUID.randomUUID(), Collections.singletonList(MUTE));

        assertTrue(told().isEmpty());
    }

    private List<String> told() {
        return platform.sentTexts().stream().map(sent -> sent.text().plainText()).collect(Collectors.toList());
    }
}
