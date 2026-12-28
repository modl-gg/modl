package gg.modl.backend.voice.service;

import gg.modl.backend.ticket.service.TicketEvidenceService;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureGrant;
import gg.modl.backend.media.capture.CaptureGrants;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitExceededException;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.UploadTarget;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.backend.voice.settings.VoiceChatSettings;
import gg.modl.backend.voice.settings.VoiceChatSettingsStore;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class VoiceClipServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final MinecraftCredential MEMBER = MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "key-1", "lobby");
    private static final MinecraftCredential PROXY = MinecraftCredential.serverKey(ServerKeyScope.FULL, "key-0", "proxy");

    private final Server server = TestServers.server("server", "owner@example.com");
    private final MutableClock clock = new MutableClock(NOW);
    private VoiceClipRepository clips;
    private ObjectStorage storage;
    private CaptureGrants captureGrants;
    private StorageLimitPolicy limits;
    private VoiceChatSettingsStore voiceChat;
    private VoiceStoragePressure pressure;
    private VoiceExemptionService exemptions;
    private TicketEvidenceService ticketEvidence;
    private VoiceClipService service;

    @BeforeEach
    void setUp() {
        clips = mock(VoiceClipRepository.class);
        captureGrants = mock(CaptureGrants.class);
        when(captureGrants.claim(any(), anyString(), anyString(), anyString())).thenReturn(Optional.empty());
        voiceChat = mock(VoiceChatSettingsStore.class);
        evidence(true);
        limits = mock(StorageLimitPolicy.class);
        when(limits.maxUploadBytes(MediaCategory.VOICE)).thenReturn(8L * 1024 * 1024);
        storage = mock(ObjectStorage.class);
        when(storage.presignUpload(anyString(), anyString(), anyLong()))
            .thenReturn(new UploadTarget("https://storage.example/upload", "PUT", Map.of(), NOW.plus(UploadTarget.VALIDITY)));
        pressure = mock(VoiceStoragePressure.class);
        exemptions = mock(VoiceExemptionService.class);
        ticketEvidence = mock(TicketEvidenceService.class);
        service = new VoiceClipService(clips, captureGrants, voiceChat, exemptions, pressure, limits, storage,
            ticketEvidence, new ImmediateUnitOfWork(), clock);
    }

    @Test
    void theFileIsServedOnlyForTheRevisionTheCallerNames() {
        when(clips.findById("clip")).thenReturn(Optional.of(complete("b")));
        when(storage.stat("key-b")).thenReturn(Optional.of(new StoredObject("key-b", 900, VoiceClipService.CONTENT_TYPE, NOW)));

        assertThat(service.completedFile("clip", "b".repeat(64)).size()).isEqualTo(900);
        assertThatThrownBy(() -> service.completedFile("clip", "a".repeat(64)))
            .isInstanceOf(ConflictException.class)
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_CLIP_CHANGED);
    }

    @Test
    void aFileRemovedByARewriteBetweenTheReadsIsAChangedClip() {
        when(clips.findById("clip")).thenReturn(Optional.of(complete("a"))).thenReturn(Optional.of(complete("b")));
        when(storage.stat("key-a")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.completedFile("clip", "a".repeat(64)))
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_CLIP_CHANGED);
    }

    @Test
    void aClipWithoutItsFileIsNotFound() {
        when(clips.findById("clip")).thenReturn(Optional.of(complete("a")));
        when(storage.stat("key-a")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.completedFile("clip", "a".repeat(64)))
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_CLIP_NOT_FOUND);
        assertThatThrownBy(() -> service.completedFile("missing", "a".repeat(64)))
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_CLIP_NOT_FOUND);
    }

    private static VoiceClip complete(String revision) {
        return VoiceClip.builder().id("clip").targetUuid(VoiceTestClips.TARGET).status(MediaStatus.COMPLETE)
            .storageKey("key-" + revision).sha256(revision.repeat(64)).createdAt(NOW).build();
    }

    @Test
    void aClipOfAnExemptPlayerIsRefusedBeforeStorageIsReserved() {
        when(exemptions.exempt(VoiceTestClips.TARGET)).thenReturn(true);

        assertThatThrownBy(() -> service.initUpload(server, PROXY, upload(null)))
            .isInstanceOf(ConflictException.class)
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_TARGET_EXEMPT);
        verify(pressure, never()).reserve(any(), anyString(), anyLong());
        verify(clips, never()).insert(any());
    }

    @Test
    void aMemberUploadWithoutACaptureRequestIsRefused() {
        assertThatThrownBy(() -> service.initUpload(server, MEMBER, upload(null)))
            .isInstanceOf(ForbiddenException.class)
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_CAPTURE_REQUEST_INVALID);
        assertThatThrownBy(() -> service.initUpload(server, MEMBER, upload("unknown-request")))
            .isInstanceOf(ForbiddenException.class);
        verify(clips, never()).insert(any());
    }

    @Test
    void aMemberUploadRecordsTheGrantItClaimed() {
        when(captureGrants.claim(MediaKind.VOICE, "request-1", "lobby", VoiceTestClips.TARGET))
            .thenReturn(Optional.of(new CaptureGrant(MediaKind.VOICE, "request-1", "lobby", VoiceTestClips.TARGET,
                CaptureRequesterKind.CORE, "staff-uuid", null)));

        service.initUpload(server, MEMBER, upload("request-1"));

        ArgumentCaptor<VoiceClip> stored = ArgumentCaptor.forClass(VoiceClip.class);
        verify(clips).insert(stored.capture());
        assertThat(stored.getValue().captureRequestId()).isEqualTo("request-1");
        assertThat(stored.getValue().uploaderKeyId()).isEqualTo("key-1");
        assertThat(stored.getValue().requesterId()).isEqualTo("staff-uuid");
    }

    @Test
    void aGrantIsClaimedOnlyAfterTheUploadCanProceed() {
        evidence(false);
        assertThatThrownBy(() -> service.initUpload(server, MEMBER, upload("request-1")))
            .isInstanceOf(ConflictException.class)
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_EVIDENCE_DISABLED);

        evidence(true);
        assertThatThrownBy(() -> service.initUpload(server, MEMBER, new VoiceClipUpload(VoiceTestClips.TARGET, 0, 2_000, 2,
            "1.21.11", "lobby", "request-1", VoiceClipReason.REPORT, VoicePluginName.SIMPLE_VOICE_CHAT, "2.6.27")))
            .isInstanceOf(ValidationException.class);

        verify(captureGrants, never()).claim(any(), anyString(), anyString(), anyString());
    }

    @Test
    void aRefusedGrantReservesNoSpace() {
        assertThatThrownBy(() -> service.initUpload(server, MEMBER, upload("request-1"))).isInstanceOf(ForbiddenException.class);

        verify(pressure, never()).reserve(any(), anyString(), anyLong());
        verify(clips, never()).insert(any());
    }

    @Test
    void aFailedReservationRestoresTheGrant() {
        CaptureGrant grant = new CaptureGrant(MediaKind.VOICE, "request-1", "lobby", VoiceTestClips.TARGET,
            CaptureRequesterKind.CORE, "staff-uuid", null);
        when(captureGrants.claim(MediaKind.VOICE, "request-1", "lobby", VoiceTestClips.TARGET)).thenReturn(Optional.of(grant));
        doThrow(new StorageLimitExceededException("full")).when(pressure).reserve(any(), anyString(), anyLong());

        assertThatThrownBy(() -> service.initUpload(server, MEMBER, upload("request-1")))
            .isInstanceOf(StorageLimitExceededException.class);

        verify(captureGrants).restore(grant);
        verify(clips, never()).insert(any());
    }

    @Test
    void aFailedInsertRestoresTheGrant() {
        CaptureGrant grant = new CaptureGrant(MediaKind.VOICE, "request-1", "lobby", VoiceTestClips.TARGET,
            CaptureRequesterKind.CORE, "staff-uuid", null);
        when(captureGrants.claim(MediaKind.VOICE, "request-1", "lobby", VoiceTestClips.TARGET)).thenReturn(Optional.of(grant));
        doThrow(new IllegalStateException("database unavailable")).when(clips).insert(any());

        assertThatThrownBy(() -> service.initUpload(server, MEMBER, upload("request-1"))).isInstanceOf(IllegalStateException.class);

        verify(captureGrants).restore(grant);
        verify(limits).cancel(anyString());
    }

    @Test
    void aClipForABackendCaptureIsLinkedToItsTicketInTheInsertUnit() {
        CaptureGrant grant = new CaptureGrant(MediaKind.VOICE, "flag-1", "lobby", VoiceTestClips.TARGET,
            CaptureRequesterKind.BACKEND, null, "ticket-7");
        when(captureGrants.claim(MediaKind.VOICE, "flag-1", "lobby", VoiceTestClips.TARGET)).thenReturn(Optional.of(grant));

        service.initUpload(server, MEMBER, upload("flag-1"));

        verify(clips).insert(any());
        verify(ticketEvidence).linkRequestedCapture(eq(server), eq("ticket-7"), any());
    }

    @Test
    void aClipForACoreCaptureIsNotLinkedToATicket() {
        CaptureGrant grant = new CaptureGrant(MediaKind.VOICE, "request-1", "lobby", VoiceTestClips.TARGET,
            CaptureRequesterKind.CORE, "instance", null);
        when(captureGrants.claim(MediaKind.VOICE, "request-1", "lobby", VoiceTestClips.TARGET)).thenReturn(Optional.of(grant));

        service.initUpload(server, MEMBER, upload("request-1"));

        verify(clips).insert(any());
        verify(ticketEvidence, never()).linkRequestedCapture(any(), anyString(), any());
    }

    @Test
    void evidenceThatIsOffRefusesEveryUpload() {
        evidence(false);

        assertThatThrownBy(() -> service.initUpload(server, PROXY, upload(null)))
            .isInstanceOf(ConflictException.class)
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_EVIDENCE_DISABLED);
        verify(clips, never()).insert(any());
    }

    @Test
    void aFullTrustUploadNeedsNoCaptureRequest() {
        service.initUpload(server, PROXY, upload(null));

        verify(clips).insert(any());
    }

    private void evidence(boolean enabled) {
        VoiceChatSettings settings = new VoiceChatSettings(VoiceChatSettings.DEFAULTS.voiceMutes(), enabled,
            VoiceChatSettings.DEFAULTS.bufferEveryone(), VoiceChatSettings.DEFAULTS.windowSeconds(), VoiceChatSettings.DEFAULTS.contextSpeakers(),
            VoiceChatSettings.DEFAULTS.maxContextSpeakers(), VoiceChatSettings.DEFAULTS.memoryShareMb(),
            VoiceChatSettings.DEFAULTS.clipSeconds(), "", null, null);
        when(voiceChat.versioned()).thenReturn(new VersionedSettings<>(settings, 1L, NOW));
    }

    private static VoiceClipUpload upload(@Nullable String captureRequestId) {
        return new VoiceClipUpload(VoiceTestClips.TARGET, 4_096, 2_000, 2, "1.21.11", "lobby", captureRequestId,
            VoiceClipReason.REPORT, VoicePluginName.SIMPLE_VOICE_CHAT, "2.6.27");
    }
}
