package gg.modl.minecraft.voice.plasmo;

import gg.modl.minecraft.core.voice.VoiceEvidenceTap;
import gg.modl.minecraft.voice.plasmo.PlasmoAudienceSampler.Audience;
import gg.modl.minecraft.voice.plasmo.PlasmoAudienceSampler.SourceUse;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlasmoAudienceSamplerTest {
    private static final UUID SPEAKER = UUID.randomUUID();
    private static final UUID NEAR = UUID.randomUUID();
    private static final UUID MEMBER = UUID.randomUUID();
    private static final long GROUP = 77L;

    private final SourceUse proximity = new SourceUse(UUID.randomUUID(), (short) 16, VoiceEvidenceTap.NO_GROUP);
    private final SourceUse group = new SourceUse(UUID.randomUUID(), (short) 16, GROUP);
    private long now = 10_000L;
    private int rangeChecks;
    private final PlasmoAudienceSampler sampler = new PlasmoAudienceSampler(() -> now);

    @Test
    void aSourceIsSampledOncePerSecondWhileTheSpeakerTalks() {
        assertEquals(Optional.of(heardBy(VoiceEvidenceTap.NO_GROUP, NEAR)), near());
        for (int packet = 0; packet < 49; packet++) {
            now += 20;
            assertEquals(Optional.empty(), near());
        }
        now += 20;

        assertEquals(Optional.of(heardBy(VoiceEvidenceTap.NO_GROUP, NEAR)), near());
        assertEquals(2, rangeChecks);
    }

    @Test
    void aProximityAndAGroupSourceAtOnceReportTheUnionWithTheGroup() {
        near();

        assertEquals(Optional.of(heardBy(GROUP, NEAR, MEMBER)), member());
        now += 20;
        assertEquals(Optional.empty(), near());
        assertEquals(Optional.empty(), member());
    }

    @Test
    void aGroupThatStoppedIsLeftOutHalfASecondLater() {
        near();
        member();

        now += PlasmoAudienceSampler.ACTIVE_MILLIS;
        assertEquals(Optional.empty(), near());
        now += 1;

        assertEquals(Optional.of(heardBy(VoiceEvidenceTap.NO_GROUP, NEAR)), near());
    }

    @Test
    void anotherDistanceIsSampledAtOnce() {
        near();

        assertEquals(Optional.of(heardBy(VoiceEvidenceTap.NO_GROUP)),
                sampler.sample(SPEAKER, new SourceUse(proximity.getSource(), (short) 4, VoiceEvidenceTap.NO_GROUP),
                        Collections::emptySet));
    }

    @Test
    void aSpeakerWhoDisconnectedStartsOver() {
        near();
        sampler.forget(SPEAKER);

        assertEquals(Optional.of(heardBy(GROUP, MEMBER)), member());
    }

    private Optional<Audience> near() {
        return sampler.sample(SPEAKER, proximity, () -> {
            rangeChecks++;
            return Collections.singleton(NEAR);
        });
    }

    private Optional<Audience> member() {
        return sampler.sample(SPEAKER, group, () -> Collections.singleton(MEMBER));
    }

    private static Audience heardBy(long groupHash, UUID... listeners) {
        Set<UUID> heard = new HashSet<>(Arrays.asList(listeners));
        return new Audience(heard, groupHash);
    }
}
