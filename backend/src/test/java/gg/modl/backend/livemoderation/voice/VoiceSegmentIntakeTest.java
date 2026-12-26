package gg.modl.backend.livemoderation.voice;

import static gg.modl.backend.livemoderation.voice.LiveVoiceFixtures.SPEAKER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.protobuf.ByteString;
import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.livemoderation.LiveModerationFailures;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.service.PlayerPlacements;
import gg.modl.backend.voice.service.VoiceExemptionService;
import gg.modl.proto.modl.v1.VoiceSegmentUpload;
import gg.modl.proto.modl.v1.VoiceSpan;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VoiceSegmentIntakeTest {
    private static final MinecraftCredential MEMBER = MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "key-lobby", "lobby");

    private final MutableClock clock = new MutableClock(LiveVoiceFixtures.NOW);
    private final LiveModerationSettingsStore settings = mock(LiveModerationSettingsStore.class);
    private final WatchedSpeakers speakers = mock(WatchedSpeakers.class);
    private final PlayerPlacements placements = mock(PlayerPlacements.class);
    private final VoiceExemptionService exemptions = mock(VoiceExemptionService.class);
    private final SegmentQueue queue = new SegmentQueue(1 << 20);
    private final LiveStats stats = new LiveStats(clock);
    private final VoiceSegmentIntake intake = new VoiceSegmentIntake(settings, speakers, placements, exemptions, new BucketPool(), queue,
        stats, clock);

    @BeforeEach
    void setUp() {
        when(settings.current()).thenReturn(LiveVoiceFixtures.settings(LiveVoiceMode.OBSERVE));
        when(speakers.mayBeHeard(SPEAKER)).thenReturn(true);
        when(placements.recentlyPlacedOn(SPEAKER, "lobby")).thenReturn(true);
    }

    @Test
    void aSegmentOfAWatchedPlacedSpeakerIsQueuedForTheServerOfItsKey() throws InterruptedException {
        assertThat(intake.accept(MEMBER, LiveVoiceFixtures.upload().setServerName("forged").build())).isNotBlank();

        LiveSegment queued = queue.poll(0, TimeUnit.MILLISECONDS).orElseThrow();
        assertThat(queued.serverName()).isEqualTo("lobby");
        assertThat(queued.speakerUuid()).isEqualTo(SPEAKER);
        assertThat(queued.uploaderKeyId()).isEqualTo("key-lobby");
        assertThat(queued.speechMs()).isEqualTo(500);
        assertThat(stats.lastHour(LiveStats.Counter.VOICE_SPEECH_MS)).isEqualTo(500);
    }

    @Test
    void aSegmentIsRefusedWhileLiveVoiceIsOff() {
        when(settings.current()).thenReturn(LiveVoiceFixtures.settings(LiveVoiceMode.OFF));

        assertRefused(LiveVoiceFixtures.upload(), LiveModerationFailures.LIVE_VOICE_OFF);
    }

    @Test
    void aSegmentOfAnUnwatchedSpeakerIsRefused() {
        when(speakers.mayBeHeard(SPEAKER)).thenReturn(false);

        assertRefused(LiveVoiceFixtures.upload(), VoiceFailures.VOICE_SEGMENT_SPEAKER_REFUSED);
    }

    @Test
    void aSegmentOfASpeakerOnAnotherServerIsRefusedButACoreMaySendIt() {
        when(placements.recentlyPlacedOn(SPEAKER, "lobby")).thenReturn(false);

        assertRefused(LiveVoiceFixtures.upload(), VoiceFailures.VOICE_SEGMENT_SPEAKER_REFUSED);
        assertThat(intake.accept(MinecraftCredential.internalKey(), LiveVoiceFixtures.upload().build())).isNotBlank();
        verify(placements, never()).recentlyPlacedOn(eq(SPEAKER), isNull());
    }

    @Test
    void theLastWordsOfASpeakerWhoJustLeftAreAcceptedOnlyFromTheServerTheyLeft() {
        MinecraftCredential survival = MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "key-survival", "survival");
        when(placements.placedOn(SPEAKER, "lobby")).thenReturn(false);

        assertThat(intake.accept(MEMBER, LiveVoiceFixtures.upload().build())).isNotBlank();
        assertThatThrownBy(() -> intake.accept(survival, LiveVoiceFixtures.upload().build()))
            .isInstanceOfSatisfying(BaseApplicationException.class,
                failure -> assertThat(failure.getMachineCode()).isEqualTo(VoiceFailures.VOICE_SEGMENT_SPEAKER_REFUSED));
    }

    @Test
    void aSegmentOfAnExemptSpeakerIsRefused() {
        when(exemptions.exempt(SPEAKER)).thenReturn(true);

        assertRefused(LiveVoiceFixtures.upload(), VoiceFailures.VOICE_SEGMENT_SPEAKER_REFUSED);
    }

    @Test
    void aSegmentWhoseAudioLengthOrSpansDoNotFitIsInvalid() {
        assertRefused(LiveVoiceFixtures.upload().setOggOpus(ByteString.copyFromUtf8("not audio")), VoiceFailures.VOICE_SEGMENT_INVALID);
        assertRefused(LiveVoiceFixtures.upload().setDurationMs(9_000), VoiceFailures.VOICE_SEGMENT_INVALID);
        assertRefused(LiveVoiceFixtures.upload().clearSpans(), VoiceFailures.VOICE_SEGMENT_INVALID);
        assertRefused(LiveVoiceFixtures.upload().addSpans(VoiceSpan.newBuilder().setStartMs(900).setEndMs(800)),
            VoiceFailures.VOICE_SEGMENT_INVALID);
        assertRefused(LiveVoiceFixtures.upload().addSpans(VoiceSpan.newBuilder().setStartMs(900).setEndMs(2_100)),
            VoiceFailures.VOICE_SEGMENT_INVALID);
        assertThat(queue.bytes()).isZero();
    }

    @Test
    void aCredentialMaySendEightMegabytesAMinute() {
        VoiceSegmentUpload large = LiveVoiceFixtures.upload().setOggOpus(ByteString.copyFrom(new byte[512 * 1024])).build();
        for (int sent = 0; sent < 16; sent++) {
            assertRefused(large.toBuilder(), VoiceFailures.VOICE_SEGMENT_INVALID);
        }

        assertThatThrownBy(() -> intake.accept(MEMBER, large)).isInstanceOf(TooManyRequestsException.class);
        assertThat(intake.accept(MinecraftCredential.instanceKey(), LiveVoiceFixtures.upload().build())).isNotBlank();
    }

    @Test
    void aSegmentThatStartsInTheFutureStartsNow() throws InterruptedException {
        intake.accept(MEMBER, LiveVoiceFixtures.upload().setStartedAtMs(clock.millis() + 60_000).build());

        assertThat(queue.poll(0, TimeUnit.MILLISECONDS).orElseThrow().startedAt()).isEqualTo(LiveVoiceFixtures.NOW);
    }

    private void assertRefused(VoiceSegmentUpload.Builder upload, String code) {
        assertThatThrownBy(() -> intake.accept(MEMBER, upload.build()))
            .isInstanceOfSatisfying(BaseApplicationException.class, failure -> assertThat(failure.getMachineCode()).isEqualTo(code));
    }
}
