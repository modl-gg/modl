package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.mute.ChatMuteRoster;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceRosterPublisherTest {
    private final VoiceMuteRoster roster = new VoiceMuteRoster(failure -> { });
    private final ChatMuteRoster chatMutes = new ChatMuteRoster();
    private final List<VoiceMuteRosterEvent> sent = new ArrayList<>();
    private final AtomicBoolean accepted = new AtomicBoolean(true);
    private final AtomicLong now = new AtomicLong(1_000);
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final VoiceRosterPublisher publisher = new VoiceRosterPublisher(roster, chatMutes,
            envelope -> sent.add(envelope.getVoiceMuteRoster()), accepted::get, now::get, logger);

    @Test
    void nothingIsSentWhenTheHubDidNotAcceptTheVoiceTopic() {
        accepted.set(false);
        roster.mute(UUID.randomUUID(), VoiceMuteRoster.PERMANENT);

        publisher.connected();
        publisher.tick();

        assertTrue(sent.isEmpty());
    }

    @Test
    void aConnectSendsTheRosterAndATickSendsItAgainOnlyAfterAChangeOrTheSnapshotInterval() {
        UUID player = UUID.randomUUID();
        roster.mute(player, 90_000);

        publisher.connected();
        publisher.tick();
        assertEquals(1, sent.size());
        assertEquals(player.toString(), sent.get(0).getEntries(0).getMinecraftUuid());
        assertEquals(90_000, sent.get(0).getEntries(0).getUntilMs());

        roster.unmute(player);
        publisher.tick();
        assertEquals(2, sent.size());
        assertEquals(0, sent.get(1).getEntriesCount());
        assertTrue(sent.get(1).getRevision() > sent.get(0).getRevision());

        now.addAndGet(VoiceRosterPublisher.SNAPSHOT_MILLIS);
        publisher.tick();
        assertEquals(3, sent.size());
    }

    @Test
    void aLostRosterIsSentAgainWhenTheHubAsks() {
        publisher.connected();
        publisher.resend();
        publisher.tick();
        publisher.tick();

        assertEquals(2, sent.size());
    }

    @Test
    void aLargeRosterIsSplitIntoPagesThatShareOneRevision() {
        for (int index = 0; index < MuteRosterPages.PAGE_SIZE + 1; index++) roster.mute(UUID.randomUUID(), VoiceMuteRoster.PERMANENT);

        publisher.connected();

        assertEquals(2, sent.size());
        assertEquals(sent.get(0).getRevision(), sent.get(1).getRevision());
        assertEquals(2, sent.get(1).getPageCount());
        assertEquals(1, sent.get(1).getPage());
        assertFalse(sent.get(0).getEntries(0).hasUntilMs());
    }

    @Test
    void chatMutesAndMutedCommandsTravelWithTheVoiceMutes() {
        UUID player = UUID.randomUUID();
        chatMutes.useMutedCommands(Arrays.asList("msg", "me"));
        chatMutes.mute(player, mute("first", 90_000L));
        chatMutes.mute(UUID.randomUUID(), mute("ended", now.get()));

        publisher.connected();

        assertEquals(Arrays.asList("msg", "me"), sent.get(0).getMutedCommandsList());
        assertEquals(1, sent.get(0).getChatEntriesCount());
        SimplePunishment received = ChatMuteProtos.fromProto(sent.get(0).getChatEntries(0));
        assertEquals(Arrays.asList("ABC123", "first", "Mod", "Be kind"), Arrays.asList(received.getId(),
                received.getDescription(), received.getIssuerName(), received.getPlayerDescription()));
        assertEquals(90_000L, received.getExpiration());
        assertTrue(received.mutesChat());

        chatMutes.unmute(player);
        publisher.tick();
        assertEquals(0, sent.get(1).getChatEntriesCount());
    }

    @Test
    void longChatMutesAreSpreadSoEveryPageFitsARealtimeFrame() {
        int players = 400;
        for (int index = 0; index < players; index++) {
            chatMutes.mute(UUID.randomUUID(), mute(String.join("", Collections.nCopies(256, "\u20ac")), 90_000L));
        }

        publisher.connected();

        int entries = 0;
        for (VoiceMuteRosterEvent page : sent) {
            assertTrue(page.getSerializedSize() < 60_000, "page of " + page.getSerializedSize() + " bytes");
            entries += page.getChatEntriesCount();
        }
        assertEquals(players, entries);
        assertTrue(logger.warnings().isEmpty());
    }

    private static SimplePunishment mute(String reason, Long until) {
        return new SimplePunishment("MUTE", "MUTE", until, reason, "ABC123", "Mod", 5L, "Be kind", true, 1, false, true, false);
    }

    @Test
    void expiredMutesAreLeftOutAndTheEpochStaysTheSameForThisStart() {
        roster.mute(UUID.randomUUID(), now.get());

        publisher.connected();
        publisher.disconnected();
        publisher.connected();

        assertEquals(0, sent.get(0).getEntriesCount());
        assertEquals(publisher.epoch(), sent.get(1).getEpoch());
    }

    @Test
    void moreMutesThanSixteenPagesHoldAreCutWithOneWarning() {
        for (int index = 0; index < MuteRosterPages.PAGE_SIZE * MuteRosterPages.MAX_PAGES + 3; index++) roster.mute(UUID.randomUUID(), VoiceMuteRoster.PERMANENT);

        publisher.connected();
        now.addAndGet(VoiceRosterPublisher.SNAPSHOT_MILLIS);
        publisher.tick();

        assertEquals(MuteRosterPages.MAX_PAGES * 2, sent.size());
        assertEquals(1, logger.warnings().size());
    }

    @Test
    void mutedCommandsThatDoNotFitAreNamedOnceInTheConsole() {
        List<String> commands = new ArrayList<>(Collections.singletonList(String.join("", Collections.nCopies(MuteRosterPages.MAX_COMMAND_LENGTH + 1, "x"))));
        for (int index = 0; index < MuteRosterPages.MAX_MUTED_COMMANDS; index++) commands.add("command" + index);
        chatMutes.useMutedCommands(commands.subList(1, commands.size()));
        publisher.connected();
        assertTrue(logger.warnings().isEmpty());

        chatMutes.useMutedCommands(commands);
        publisher.connected();
        publisher.connected();

        assertEquals(MuteRosterPages.MAX_MUTED_COMMANDS, sent.get(1).getMutedCommandsCount());
        assertEquals(1, logger.warnings().size());
        assertTrue(logger.warnings().get(0).contains("muted_commands in config.yml"), logger.warnings().get(0));
    }
}
