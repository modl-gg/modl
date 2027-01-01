package gg.modl.backend.hostedimport.storage;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.hostedimport.archive.ArchiveManifest;
import gg.modl.backend.hostedimport.archive.ArchiveManifest.StoredObjectRecord;
import gg.modl.backend.hostedimport.model.IssueCode;
import gg.modl.backend.hostedimport.model.IssueLog;
import gg.modl.backend.hostedimport.storage.ImportedKeyPlan.PlannedObject;
import gg.modl.backend.storage.local.ObjectKeyPaths;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ImportedKeyPlanTest {
    private static final String PREFIX = "server_example/";

    private final IssueLog issues = new IssueLog();

    @ParameterizedTest
    @CsvSource({
        "evidence/a.png, image/png, evidence/a.png, image/png",
        "evidence/a.png, IMAGE/PNG, evidence/a.png, image/png",
        "evidence/a.svg, image/svg+xml, evidence/a.bin, application/octet-stream",
        "evidence/a.html, text/html, evidence/a.bin, application/octet-stream",
        "evidence/a.lnk, image/png, evidence/a.bin, image/png",
        "evidence/page.png, text/html, evidence/page.png, application/octet-stream",
        "tickets/new/a.png, image/png, tickets/imported/a.png, image/png",
        "mystery/a.png, image/png, mystery/a.png, image/png",
        "mystery/a.dat, application/x-unknown, mystery/a.bin, application/octet-stream",
        "replays/r1.modlreplay, application/octet-stream, replays/r1.modlreplay, application/octet-stream",
        "replays/r2.modlreplay, image/png, replays/r2.modlreplay, application/octet-stream"
    })
    void everyObjectGetsAKeyAndAContentTypeModlServesSafely(String exported, String declaredType, String local, String contentType) {
        PlannedObject planned = planned(exported, declaredType);

        assertThat(planned.localKey()).isEqualTo("modl_instance/" + local);
        assertThat(planned.contentType()).isEqualTo(contentType);
    }

    @ParameterizedTest
    @ValueSource(strings = {"evidence/../../secret.png", "evidence//a.png", "evidence/.hidden", "evidence/a b.png", "evidence/con/a.png"})
    void aKeyThatIsNoLocalPathIsReplacedInsideItsFolder(String exported) {
        PlannedObject planned = planned(exported, "image/png");

        assertThat(planned.localKey()).matches("modl_instance/evidence/i-[0-9a-f]{32}(\\.[a-z]+)?");
        assertThat(ObjectKeyPaths.isValidKey(planned.localKey())).isTrue();
        assertThat(issues.tally().issues()).containsKey(IssueCode.FILE_KEY_RENAMED);
    }

    @Test
    void twoKeysThatDifferOnlyInCaseGetTwoLocalKeys() {
        ImportedKeyPlan plan = plan(object("evidence/A.png", "image/png"), object("evidence/a.png", "image/png"));

        assertThat(plan.objects()).extracting(PlannedObject::localKey).first().isEqualTo("modl_instance/evidence/A.png");
        assertThat(plan.objects()).extracting(PlannedObject::localKey).last().asString()
            .matches("modl_instance/evidence/i-[0-9a-f]{32}\\.png");
        assertThat(issues.tally().issues().get(IssueCode.FILE_CASE_CONFLICT).samples()).containsExactly(PREFIX + "evidence/a.png");
    }

    @Test
    void anObjectWhoseKeyIsAlsoAFolderIsMovedOutOfTheWay() {
        ImportedKeyPlan plan = plan(object("evidence/a", "image/png"), object("evidence/a/b.png", "image/png"));

        assertThat(plan.objects()).extracting(PlannedObject::localKey).first().asString().matches("modl_instance/evidence/i-[0-9a-f]{32}");
        assertThat(plan.objects()).extracting(PlannedObject::localKey).last().isEqualTo("modl_instance/evidence/a/b.png");
    }

    @Test
    void onlyAnExportedKeyIsFound() {
        ImportedKeyPlan plan = plan(object("evidence/a.png", "image/png"));

        assertThat(plan.forOriginalKey(PREFIX + "evidence/a.png")).map(PlannedObject::localKey).contains("modl_instance/evidence/a.png");
        assertThat(plan.forOriginalKey("evidence/a.png")).isEmpty();
        assertThat(plan.size()).isEqualTo(1);
    }

    private PlannedObject planned(String exported, String contentType) {
        Optional<PlannedObject> planned = plan(object(exported, contentType)).forOriginalKey(PREFIX + exported);
        return planned.orElseThrow();
    }

    private ImportedKeyPlan plan(StoredObjectRecord... objects) {
        ArchiveManifest manifest = new ArchiveManifest("export", null, new ArchiveManifest.Source(null, null, null, null),
            new ArchiveManifest.EntryRecord("server.json", 1, ""), List.of(), List.of(), PREFIX, List.of(), Arrays.asList(objects), List.of(), 1);
        return ImportedKeyPlan.of(manifest, issues);
    }

    private static StoredObjectRecord object(String relativeKey, String contentType) {
        return new StoredObjectRecord(PREFIX + relativeKey, 1, contentType, "");
    }
}
