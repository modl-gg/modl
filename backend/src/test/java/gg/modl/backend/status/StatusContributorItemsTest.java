package gg.modl.backend.status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

import gg.modl.backend.livemoderation.voice.LiveVoiceStatusFacts;
import gg.modl.backend.status.facts.AiModerationStatusFacts;
import gg.modl.backend.status.facts.BackupStatusFacts;
import gg.modl.backend.status.facts.DatabaseStatusFacts;
import gg.modl.backend.status.facts.EmailStatusFacts;
import gg.modl.backend.status.facts.InstanceStatusFacts;
import gg.modl.backend.status.facts.NetworkStatusFacts;
import gg.modl.backend.status.facts.StorageStatusFacts;
import gg.modl.backend.status.facts.UpdateStatusFacts;
import gg.modl.backend.status.facts.VoiceStatusFacts;
import gg.modl.backend.transcription.usage.TranscriptionStatusFacts;
import gg.modl.backend.voice.service.VoiceStoragePressure;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class StatusContributorItemsTest {
    private static final List<Class<? extends StatusContributor>> CONTRIBUTORS = List.of(
        InstanceStatusFacts.class,
        NetworkStatusFacts.class,
        DatabaseStatusFacts.class,
        StorageStatusFacts.class,
        VoiceStoragePressure.class,
        BackupStatusFacts.class,
        EmailStatusFacts.class,
        AiModerationStatusFacts.class,
        TranscriptionStatusFacts.class,
        VoiceStatusFacts.class,
        LiveVoiceStatusFacts.class,
        UpdateStatusFacts.class);

    @Test
    void everyItemBelongsToExactlyOneContributor() {
        Stream<StatusItem> items = CONTRIBUTORS.stream()
            .flatMap(contributor -> mock(contributor, CALLS_REAL_METHODS).items().stream());

        assertThat(items).containsExactlyInAnyOrder(StatusItem.values());
    }
}
