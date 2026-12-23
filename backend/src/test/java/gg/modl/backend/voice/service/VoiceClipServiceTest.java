package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.UploadTarget;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.data.VoiceRequesterKind;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.time.Instant;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class VoiceClipServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final MinecraftCredential MEMBER = new MinecraftCredential(ServerKeyScope.BEHIND_PROXY, "key-1", "lobby");
    private static final MinecraftCredential PROXY = new MinecraftCredential(ServerKeyScope.FULL, "key-0", "proxy");

    private final Server server = TestServers.server("server", "owner@example.com");
    private final MutableClock clock = new MutableClock(NOW);
    private VoiceClipRepository clips;
    private VoiceCaptureRequests captureRequests;
    private VoiceClipService service;

    @BeforeEach
    void setUp() {
        clips = mock(VoiceClipRepository.class);
        captureRequests = new VoiceCaptureRequests(clock);
        StorageLimitPolicy limits = mock(StorageLimitPolicy.class);
        when(limits.maxUploadBytes(MediaCategory.VOICE)).thenReturn(8L * 1024 * 1024);
        ObjectStorage storage = mock(ObjectStorage.class);
        when(storage.presignUpload(anyString(), anyString(), anyLong()))
            .thenReturn(new UploadTarget("https://storage.example/upload", "PUT", Map.of(), NOW.plus(UploadTarget.VALIDITY)));
        service = new VoiceClipService(clips, captureRequests, mock(VoiceStoragePressure.class), limits, storage,
            new ImmediateUnitOfWork(), clock);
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
    void aMemberUploadAnswersItsCaptureRequestOnce() {
        captureRequests.register(new VoiceCaptureGrant("request-1", "lobby", VoiceTestClips.TARGET, VoiceRequesterKind.CORE,
            "staff-uuid"));

        service.initUpload(server, MEMBER, upload("request-1"));

        ArgumentCaptor<VoiceClip> stored = ArgumentCaptor.forClass(VoiceClip.class);
        verify(clips).insert(stored.capture());
        assertThat(stored.getValue().captureRequestId()).isEqualTo("request-1");
        assertThat(stored.getValue().uploaderKeyId()).isEqualTo("key-1");
        assertThat(stored.getValue().requesterId()).isEqualTo("staff-uuid");
        assertThatThrownBy(() -> service.initUpload(server, MEMBER, upload("request-1"))).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aCaptureRequestForAnotherTargetDoesNotAdmitTheUpload() {
        captureRequests.register(new VoiceCaptureGrant("request-1", "lobby", VoiceTestClips.REPORTER, VoiceRequesterKind.CORE,
            "staff-uuid"));

        assertThatThrownBy(() -> service.initUpload(server, MEMBER, upload("request-1"))).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aFullTrustUploadNeedsNoCaptureRequest() {
        service.initUpload(server, PROXY, upload(null));

        verify(clips).insert(any());
    }

    private static VoiceClipUpload upload(@Nullable String captureRequestId) {
        return new VoiceClipUpload(VoiceTestClips.TARGET, 4_096, 2_000, 2, "1.21.11", "lobby", captureRequestId,
            VoiceClipReason.REPORT, VoicePluginName.SIMPLE_VOICE_CHAT, "2.6.27");
    }
}
