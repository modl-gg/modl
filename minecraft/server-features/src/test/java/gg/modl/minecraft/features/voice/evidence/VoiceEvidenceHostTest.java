package gg.modl.minecraft.features.voice.evidence;

import gg.modl.evidence.budget.EvidenceKind;
import gg.modl.evidence.budget.EvidenceMemoryBudget;
import gg.modl.minecraft.api.http.response.VoiceExemptionStatus;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.VoiceAttachment;
import gg.modl.minecraft.core.voice.VoiceCapability;
import gg.modl.minecraft.core.voice.VoiceHost;
import gg.modl.minecraft.core.voice.VoiceIntegration;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.minecraft.core.voice.VoicePluginType;
import gg.modl.minecraft.core.voice.VoiceProcessingNotice;
import gg.modl.minecraft.core.voice.VoiceRuntime;
import gg.modl.minecraft.features.FakeFeatureScheduler;
import gg.modl.minecraft.features.FeaturePlayer;
import gg.modl.minecraft.features.FeaturePlayerProvider;
import gg.modl.minecraft.features.media.LocalMediaFiles;
import gg.modl.proto.modl.v1.VoiceContextPolicy;
import gg.modl.proto.modl.v1.VoiceSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceEvidenceHostTest {
    private static final UUID STAYING = new UUID(0L, 1L);
    private static final UUID LEAVING = new UUID(0L, 2L);
    private static final UUID ARRIVING = new UUID(0L, 3L);
    private static final PluginLogger LOGGER = PluginLogger.fromJul(Logger.getLogger("modl-test"));
    private static final VoiceSettings EVIDENCE_ON = VoiceSettings.newBuilder().setEvidenceEnabled(true).setBufferEveryone(true)
            .setWindowSeconds(120).setClipSeconds(60).setMemoryShareMb(16).setMaxContextSpeakers(4)
            .setContextSpeakers(VoiceContextPolicy.VOICE_CONTEXT_POLICY_TARGET_AND_CONVERSATION).build();

    @TempDir
    Path dataFolder;

    private final SwitchableVoiceService service = new SwitchableVoiceService();
    private final FakeFeatureScheduler scheduler = FakeFeatureScheduler.inline();
    private final List<Collection<UUID>> exemptionQueries = new ArrayList<>();
    private final VoiceProcessingNotice notice = new VoiceProcessingNotice(new ImmediateVoicePlayers(), new PlainVoiceTexts());

    @Test
    void joinsAndQuitsDuringTheStartAreNotLost() {
        Set<UUID> online = new HashSet<>(Arrays.asList(STAYING, LEAVING));
        ChangingPlayers players = new ChangingPlayers(online);
        VoiceEvidenceHost host = host(players, runtime(Collections.<VoiceIntegration>emptyList()));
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

    @Test
    void withoutAVoicePluginExemptionsAreNeverAsked() {
        VoiceEvidenceHost host = host(new FixedOnlinePlayers(Collections.singleton(STAYING)),
                runtime(Collections.<VoiceIntegration>emptyList()));

        host.start(() -> {
        });
        try {
            host.apply(EVIDENCE_ON);
            host.playerJoined(STAYING);
            scheduler.runTimers();
            scheduler.runTimers();

            assertTrue(exemptionQueries.isEmpty());
        } finally {
            host.stop();
        }
    }

    @Test
    void exemptionsAreAskedForEveryoneOnceEvidenceIsTurnedOn() {
        VoiceRuntime runtime = runtime(Collections.<VoiceIntegration>singletonList(new CapturingIntegration()));
        VoiceEvidenceHost host = host(new FixedOnlinePlayers(new HashSet<>(Arrays.asList(STAYING, ARRIVING))), runtime);

        host.start(() -> {
        });
        runtime.start();
        try {
            host.apply(VoiceSettings.newBuilder().setEvidenceEnabled(false).build());
            scheduler.runTimers();
            assertTrue(exemptionQueries.isEmpty());

            host.apply(EVIDENCE_ON);
            scheduler.runTimers();

            assertEquals(1, exemptionQueries.size());
            assertEquals(new HashSet<>(Arrays.asList(STAYING, ARRIVING)), new HashSet<>(exemptionQueries.get(0)));
        } finally {
            runtime.stop();
            host.stop();
        }
    }

    private VoiceRuntime runtime(List<VoiceIntegration> integrations) {
        return VoiceRuntime.builder()
                .integrations(integrations)
                .roster(new VoiceMuteRoster(failure -> { }))
                .players(new ImmediateVoicePlayers())
                .texts(new PlainVoiceTexts())
                .sessions(notice)
                .logger(LOGGER)
                .build();
    }

    private VoiceEvidenceHost host(FeaturePlayerProvider players, VoiceRuntime runtime) {
        return VoiceEvidenceHost.builder()
                .runtime(runtime)
                .notice(notice)
                .scheduler(scheduler)
                .players(players)
                .share(EvidenceMemoryBudget.unclamped().share(EvidenceKind.VOICE, 0L))
                .files(LocalMediaFiles.voiceIn(dataFolder))
                .sender((clip, request, granted) -> CompletableFuture.completedFuture("clip"))
                .serverName(() -> "lobby")
                .minecraftVersion("26.4")
                .exemptByPermission(player -> false)
                .backend(() -> new RecordingExemptionApi(exemptionQueries,
                        asked -> CompletableFuture.completedFuture(new VoiceExemptionStatus(Collections.<UUID>emptySet(), Collections.<UUID>emptySet()))))
                .logger(LOGGER)
                .service(service)
                .build();
    }

    private static final class CapturingIntegration implements VoiceIntegration {
        @Override
        public VoicePluginType type() {
            return VoicePluginType.SIMPLE_VOICE_CHAT;
        }

        @Override
        public String installedVersion() {
            return "2.6.27";
        }

        @Override
        public VoiceAttachment attach(VoiceHost host) {
            return new VoiceAttachment() {
                @Override
                public Set<VoiceCapability> capabilities() {
                    return Collections.singleton(VoiceCapability.CAPTURE);
                }

                @Override
                public void detach() {
                }
            };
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
