package gg.modl.minecraft.core.impl.commands.player;

import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.staff.action.RecordingVoiceCapture;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.proto.modl.v1.VoiceBufferRank;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatReportCommandTest {
    private final PlayerCommandFixture fixture = new PlayerCommandFixture();
    private final ChatMessageCache messages = new ChatMessageCache();
    private final RecordingVoiceCapture voice = new RecordingVoiceCapture();
    private final PluginServices services = TestPluginServices.install(fixture.staff.cache, fixture.staff.locale);
    private final ChatReportCommand command = new ChatReportCommand(fixture.platform, fixture.staff.locale, messages,
            fixture.tickets, fixture.targets);

    @AfterEach
    void uninstallServices() {
        PluginServices.uninstall(services);
    }

    @Test
    void aPlayerWhoSaidNothingCannotBeReportedForChat() {
        services.setVoiceCaptureService(voice);

        command.chatReport(fixture.actor, PlayerCommandFixture.TARGET_NAME);

        assertEquals(Collections.singletonList("messages.no_chat_logs_available"), fixture.actor.messages());
        assertEquals(Collections.emptyList(), fixture.filedTickets);
        assertEquals(Collections.emptyList(), voice.raised());
    }

    @Test
    void theRecentChatIsFiledAsAChatReportAndTheTargetsVoiceIsKeptLonger() {
        services.setVoiceCaptureService(voice);
        messages.addMessage("lobby", fixture.target.getUuid().toString(), "Target", "buy my stuff");

        command.chatReport(fixture.actor, PlayerCommandFixture.TARGET_NAME);

        assertEquals(1, fixture.filedTickets.size());
        assertEquals("chat", fixture.filedTickets.get(0).getType());
        assertEquals(1, fixture.filedTickets.get(0).getChatMessages().size());
        assertTrue(fixture.filedTickets.get(0).getChatMessages().get(0).endsWith("Target: buy my stuff"));
        assertEquals(Collections.singletonList(fixture.target.getUuid() + ":" + VoiceBufferRank.VOICE_BUFFER_RANK_REPORTED),
                voice.raised());
    }
}
