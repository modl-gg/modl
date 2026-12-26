package gg.modl.backend.hostedimport.mapping;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.hostedimport.HostedArchiveFixture;
import gg.modl.backend.hostedimport.ImportTestContexts;
import gg.modl.backend.hostedimport.archive.ArchiveDocument;
import gg.modl.backend.hostedimport.archive.ExtendedJsonDecoder;
import gg.modl.backend.hostedimport.model.ImportSubject;
import gg.modl.backend.hostedimport.model.ImportTally;
import gg.modl.backend.hostedimport.model.IssueCode;
import gg.modl.backend.hostedimport.model.SubjectCount;
import gg.modl.backend.hostedimport.storage.ImportedKeyPlan.PlannedObject;
import gg.modl.backend.hostedimport.storage.ReplayFileVerdict;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.replay.data.ReplayDocument;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReplayMapperTest {
    private static final String FILE = "replays/r1.modlreplay";

    @TempDir
    Path directory;

    private final List<String> scanned = new ArrayList<>();

    @Test
    void aReplayThatPassesItsScanKeepsItsFormatVersion() throws IOException {
        ImportContext context = context();

        Optional<ImportedReplay> replay = mapper(context, new ReplayFileVerdict.Kept(4)).map(document("COMPLETE"));

        assertThat(stored(replay)).satisfies(mapped -> {
            assertThat(mapped.getStatus()).isEqualTo(MediaStatus.COMPLETE);
            assertThat(mapped.getFormatVersion()).isEqualTo(4);
        });
        assertThat(scanned).hasSize(1);
    }

    @Test
    void aReplayThatFailsItsScanIsRejectedAndItsFileNoLongerCountsAsImported() throws IOException {
        ImportContext context = context();

        Optional<ImportedReplay> replay = mapper(context, new ReplayFileVerdict.Refused("modl_instance/" + FILE)).map(document("COMPLETE"));

        ImportTally tally = context.issues().tally();
        assertThat(replay).contains(new ImportedReplay.RefusedFile("modl_instance/" + FILE));
        assertThat(tally.issues().get(IssueCode.RECORD_REJECTED).count()).isEqualTo(2);
        assertThat(tally.counts().get(ImportSubject.REPLAYS)).isEqualTo(new SubjectCount(0, 0, 1));
        assertThat(tally.counts().get(ImportSubject.FILES)).isEqualTo(new SubjectCount(0, -1, 1));
    }

    @Test
    void aReplayWhoseFileIsNoReplayObjectLeavesTheFilesTallyAlone() throws IOException {
        ImportContext context = context();

        Optional<ImportedReplay> replay = mapper(context, new ReplayFileVerdict.Refused(null)).map(document("COMPLETE"));

        assertThat(replay).isEmpty();
        assertThat(context.issues().tally().counts()).doesNotContainKey(ImportSubject.FILES);
    }

    @Test
    void aCompleteReplayWhoseFileIsMissingIsStoredAsFailedLikeOneMissingFromTheArchive() throws IOException {
        ImportContext context = context();

        Optional<ImportedReplay> replay = mapper(context, new ReplayFileVerdict.Missing()).map(document("COMPLETE"));

        ImportTally tally = context.issues().tally();
        assertThat(stored(replay)).satisfies(mapped -> {
            assertThat(mapped.getStatus()).isEqualTo(MediaStatus.FAILED);
            assertThat(mapped.getFormatVersion()).isNull();
            assertThat(mapped.getStorageKey()).isNull();
            assertThat(mapped.getFileSize()).isZero();
        });
        assertThat(tally.issues().get(IssueCode.REPLAY_FILE_MISSING).count()).isEqualTo(1);
        assertThat(tally.issues()).doesNotContainKey(IssueCode.RECORD_REJECTED);
        assertThat(tally.counts().get(ImportSubject.REPLAYS)).isEqualTo(new SubjectCount(0, 1, 0));
        assertThat(tally.counts()).doesNotContainKey(ImportSubject.FILES);
    }

    @Test
    void aReplayWithoutAFileIsStoredAsFailedWithoutAScan() throws IOException {
        ImportContext context = context();

        Optional<ImportedReplay> replay = mapper(context, new ReplayFileVerdict.Kept(4)).map(document("FAILED"));

        assertThat(stored(replay)).satisfies(mapped -> {
            assertThat(mapped.getStatus()).isEqualTo(MediaStatus.FAILED);
            assertThat(mapped.getFormatVersion()).isNull();
        });
        assertThat(scanned).isEmpty();
    }

    private static ReplayDocument stored(Optional<ImportedReplay> replay) {
        assertThat(replay).containsInstanceOf(ImportedReplay.Stored.class);
        return ((ImportedReplay.Stored) replay.orElseThrow()).replay();
    }

    private ImportContext context() throws IOException {
        HostedArchiveFixture fixture = new HostedArchiveFixture().object(FILE, "replay");
        return ImportTestContexts.context(ImportTestContexts.index(fixture, directory));
    }

    private ReplayMapper mapper(ImportContext context, ReplayFileVerdict verdict) {
        return new ReplayMapper(context, (PlannedObject replayFile) -> {
            scanned.add(replayFile.localKey());
            return verdict;
        });
    }

    private static ArchiveDocument document(String status) {
        String json = "{\"_id\":\"r1\",\"status\":\"" + status + "\",\"storageKey\":\"" + HostedArchiveFixture.PREFIX + FILE + "\"}";
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        return ArchiveDocument.of(ExtendedJsonDecoder.decodeLine(bytes, bytes.length));
    }
}
