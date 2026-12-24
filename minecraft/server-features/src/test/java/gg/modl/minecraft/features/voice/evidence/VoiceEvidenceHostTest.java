package gg.modl.minecraft.features.voice.evidence;

import gg.modl.evidence.budget.EvidenceKind;
import gg.modl.evidence.budget.EvidenceMemoryBudget;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.minecraft.core.voice.VoiceProcessingNotice;
import gg.modl.minecraft.core.voice.VoiceRuntime;
import gg.modl.minecraft.features.FeaturePlayer;
import gg.modl.minecraft.features.media.LocalMediaFiles;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceEvidenceHostTest {
    private static final UUID STAYING = new UUID(0L, 1L);
    private static final UUID LEAVING = new UUID(0L, 2L);
    private static final UUID ARRIVING = new UUID(0L, 3L);

    @TempDir
    Path dataFolder;

    @Test
    void joinsAndQuitsDuringTheStartAreNotLost() {
        PluginLogger logger = PluginLogger.fromJul(Logger.getLogger("modl-test"));
        SwitchableVoiceService service = new SwitchableVoiceService();
        Set<UUID> online = new HashSet<>(Arrays.asList(STAYING, LEAVING));
        ChangingPlayers players = new ChangingPlayers(online);
        VoiceProcessingNotice notice = new VoiceProcessingNotice(new ImmediateVoicePlayers(), new PlainVoiceTexts());
        VoiceEvidenceHost host = VoiceEvidenceHost.builder()
                .runtime(VoiceRuntime.builder()
                        .integrations(Collections.emptyList())
                        .roster(new VoiceMuteRoster(failure -> { }))
                        .players(new ImmediateVoicePlayers())
                        .texts(new PlainVoiceTexts())
                        .sessions(notice)
                        .logger(logger)
                        .build())
                .notice(notice)
                .scheduler(new ImmediateScheduler())
                .players(players)
                .share(EvidenceMemoryBudget.unclamped().share(EvidenceKind.VOICE, 0L))
                .files(LocalMediaFiles.voiceIn(dataFolder))
                .sender((clip, request, granted) -> CompletableFuture.completedFuture("clip"))
                .serverName(() -> "lobby")
                .minecraftVersion("26.4")
                .exemptByPermission(player -> false)
                .backend(() -> null)
                .logger(logger)
                .service(service)
                .build();
        players.whileListed = () -> {
            online.remove(LEAVING);
            host.playerLeft(LEAVING);
            online.add(ARRIVING);
            host.playerJoined(ARRIVING);
        };

        host.start(() -> {
        });
        try {
            VoiceEvidence evidence = service.current();
            assertNotNull(evidence);
            assertTrue(evidence.isPresent(STAYING));
            assertTrue(evidence.isPresent(ARRIVING));
            assertFalse(evidence.isPresent(LEAVING));
        } finally {
            host.stop();
        }
    }

    private static final class ChangingPlayers extends FixedOnlinePlayers {
        private Runnable whileListed = () -> {
        };

        private ChangingPlayers(Set<UUID> online) {
            super(online);
        }

        @Override
        public Collection<FeaturePlayer> getOnlinePlayers() {
            Collection<FeaturePlayer> listed = super.getOnlinePlayers();
            Runnable changes = whileListed;
            whileListed = () -> {
            };
            changes.run();
            return listed;
        }
    }
}
