package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.MediaKind;
import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.request.PlayerNameRequest;
import gg.modl.minecraft.api.http.response.PlayerNameResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.command.RequiresPermission;
import gg.modl.minecraft.core.command.RequiresPlayerView;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.player.PlayerLookupService;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.staff.action.StaffActionDenied;
import gg.modl.minecraft.core.staff.action.StaffActionFixture;
import gg.modl.minecraft.core.staff.action.StaffActors;
import gg.modl.minecraft.core.staff.action.StaffRequirements;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.TestAccounts;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.util.Java8Collections;
import gg.modl.minecraft.core.util.Permissions;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureService;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.VoiceBufferRank;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import revxrsal.commands.annotation.Subcommand;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceClipCommandTest {
    private static final PlayerName TARGET_NAME = PlayerName.parse("Target");

    private final StaffActionFixture fixture = new StaffActionFixture();
    private final FakeCommandActor console = FakeCommandActor.console();
    private final List<String> requests = new ArrayList<>();
    private final HttpClientHolder httpClient = TestHttpClients.connected(new FakeModlHttpClient() {
        @Override
        public CompletableFuture<PlayerNameResponse> getPlayer(PlayerNameRequest request) {
            return CompletableFuture.completedFuture(
                    new PlayerNameResponse(null, TestAccounts.account(UUID.randomUUID(), "Target"), 200));
        }

        @Override
        public CompletableFuture<Void> authorizeVoiceCapture(String minecraftUuid, String reason, @Nullable String ticketId,
                                                             ActionIssuer issuer) {
            requests.add("authorize");
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> attachEvidence(String ticketId, MediaKind kind, List<String> mediaIds) {
            requests.add("attach " + ticketId + " " + kind + " " + mediaIds);
            return CompletableFuture.completedFuture(null);
        }
    });
    private final PluginServices services = TestPluginServices.install(fixture.cache, fixture.locale);

    @AfterEach
    void uninstallServices() {
        PluginServices.uninstall(services);
    }

    @Test
    void everyBufferStateHasAMessageInTheLocale() {
        List<String> missing = new ArrayList<>();
        LocaleManager locale = new LocaleManager("en_US", null, missing::add);
        for (VoiceBufferState state : VoiceBufferState.values()) {
            locale.text("voiceclip.state." + VoiceClipCommand.stateKey(state));
        }
        assertTrue(missing.isEmpty(), missing.toString());
    }

    @Test
    void everyRefusalHasAMessageInTheLocale() {
        List<String> missing = new ArrayList<>();
        LocaleManager locale = new LocaleManager("en_US", null, missing::add);
        for (VoiceCaptureOutcome outcome : VoiceCaptureOutcome.values()) {
            if (outcome != VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_CAPTURED) locale.text(VoiceClipRefusals.key(outcome));
        }
        assertTrue(missing.isEmpty(), missing.toString());
        assertThrows(IllegalArgumentException.class,
                () -> VoiceClipRefusals.key(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_CAPTURED));
    }

    @Test
    void theReasonThatCanBeActedOnWinsOverTheOnesThatOnlyFollow() {
        assertEquals(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_UPLOAD_FAILED, VoiceClipRefusals.mostTelling(Arrays.asList(
                VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NOT_BUFFERED),
                VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_UPLOAD_FAILED))));
        assertEquals(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED, VoiceClipRefusals.mostTelling(
                Collections.singletonList(VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_UNSPECIFIED))));
        assertEquals(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NOT_BUFFERED,
                VoiceClipRefusals.mostTelling(Collections.emptyList()));
    }

    @Test
    void withVoiceEvidenceOffNothingIsAuthorized() throws StaffActionDenied {
        attach();

        assertEquals(Collections.singletonList("voiceclip.state.evidence_off"), console.messages());
        assertEquals(Collections.emptyList(), requests);
    }

    @Test
    void aRefusedCaptureSaysWhyAndAttachesNothing() throws StaffActionDenied {
        installCapture(CompletableFuture.completedFuture(
                VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_EXEMPT)));

        attach();

        assertEquals(Arrays.asList("voiceclip.capturing", "voiceclip.refused.exempt"), console.messages());
        assertEquals(Collections.singletonList("authorize"), requests);
    }

    @Test
    void aBrokenCaptureIsAnsweredAsFailed() throws StaffActionDenied {
        installCapture(Java8Collections.failedFuture(new IllegalStateException("broken")));

        attach();

        assertEquals("voiceclip.refused.failed", console.lastMessage());
    }

    @Test
    void aCapturedClipIsAttachedToTheTicket() throws StaffActionDenied {
        installCapture(CompletableFuture.completedFuture(VoiceClipOutcome.captured("clip-1")));

        attach();

        assertEquals(Arrays.asList("authorize", "attach 123456 VOICE [clip-1]"), requests);
        assertEquals("voiceclip.attached", console.lastMessage());
    }

    @Test
    void aStatusThatCouldNotBeFoundOutIsNotReportedAsNotBuffered() {
        installVoice(new FixedVoice(Collections.emptyList(), Java8Collections.failedFuture(new IllegalStateException("no answer"))));

        command().status(console, TARGET_NAME);

        assertEquals(Collections.singletonList("voiceclip.state.unknown"), console.messages());
    }

    @Test
    void everySubcommandNeedsThePlayerViewRuleAndTheCapturePermission() {
        assertTrue(VoiceClipCommand.class.isAnnotationPresent(RequiresPlayerView.class));
        int subcommands = 0;
        for (Method method : VoiceClipCommand.class.getDeclaredMethods()) {
            if (!method.isAnnotationPresent(Subcommand.class)) continue;
            subcommands++;
            RequiresPermission permission = method.getAnnotation(RequiresPermission.class);
            assertNotNull(permission, method.getName());
            assertEquals(Permissions.VOICE_CAPTURE, permission.value(), method.getName());
        }
        assertEquals(3, subcommands);
    }

    @Test
    void onlyCapturedClipsAreKeptOnceEach() {
        List<CompletableFuture<VoiceClipOutcome>> captures = Arrays.asList(
                CompletableFuture.completedFuture(VoiceClipOutcome.captured("clip-1")),
                CompletableFuture.completedFuture(VoiceClipOutcome.captured("clip-1")),
                CompletableFuture.completedFuture(VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_EXEMPT)),
                Java8Collections.failedFuture(new IllegalStateException("upload failed")));

        assertEquals(Collections.singletonList("clip-1"), VoiceClipCommand.capturedClips(VoiceClipCommand.settled(captures)));
    }

    private void attach() throws StaffActionDenied {
        command().attach(console, fixture.gate.require(StaffActors.of(console), StaffRequirements.STAFF), "123456",
                TARGET_NAME, "toxic voice");
    }

    private void installCapture(CompletableFuture<VoiceClipOutcome> capture) {
        installVoice(new FixedVoice(Collections.singletonList(capture),
                CompletableFuture.completedFuture(VoiceBufferState.BUFFERED)));
    }

    private void installVoice(VoiceCaptureService voice) {
        services.setVoiceCaptureService(voice);
    }

    private VoiceClipCommand command() {
        return new VoiceClipCommand(httpClient, fixture.platform, fixture.locale, new PlayerTargets(
                new PlayerLookupService(fixture.platform, httpClient, Runnable::run, false), fixture.platform,
                fixture.locale, fixture.moderation), "voiceclip");
    }

    private static final class FixedVoice implements VoiceCaptureService {
        private final List<CompletableFuture<VoiceClipOutcome>> captures;
        private final CompletableFuture<VoiceBufferState> state;

        FixedVoice(List<CompletableFuture<VoiceClipOutcome>> captures, CompletableFuture<VoiceBufferState> state) {
            this.captures = captures;
            this.state = state;
        }

        @Override
        public CompletableFuture<Boolean> offersVoiceCapture(UUID reporter, UUID target) {
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<VoiceBufferState> bufferState(UUID target) {
            return state;
        }

        @Override
        public void raiseBuffering(UUID target, VoiceBufferRank rank) {
        }

        @Override
        public List<CompletableFuture<VoiceClipOutcome>> captureVoice(VoiceCaptureOrder order) {
            return captures;
        }
    }
}
