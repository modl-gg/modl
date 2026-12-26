package gg.modl.backend.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.StoredObjectRoute;
import gg.modl.backend.storage.backend.SwitchableStorageFixtures;
import gg.modl.backend.storage.local.LocalObjectStorage;
import gg.modl.backend.storage.local.UploadSigner;
import gg.modl.backend.storage.s3.S3ObjectStorage;
import java.nio.file.Path;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

class StoredMediaLinksTest {
    private static final String KEY = "modl_instance/tickets/T-1/abc-shot.png";
    private static final String BUCKET_BASE = "https://cdn.example.com/modl";
    private static final String FORMER_BASE = "https://old.example.com/media";

    @TempDir
    Path root;

    @Test
    void linksIntoTheCurrentBucketMoveToTheStorageRoute() {
        StoredMediaLinks links = new StoredMediaLinks(SwitchableStorageFixtures.stable(StorageType.S3, bucket()));

        assertThat(links.current(BUCKET_BASE + "/" + KEY)).isEqualTo(StoredObjectRoute.of(KEY));
    }

    @Test
    void linksIntoAFormerBucketMoveToTheStorageRoute() {
        StoredMediaLinks links = new StoredMediaLinks(SwitchableStorageFixtures.recognizingFormerBases(
            SwitchableStorageFixtures.stable(StorageType.LOCAL, local()), List.of(FORMER_BASE)));

        assertThat(links.current(FORMER_BASE + "/" + KEY)).isEqualTo(StoredObjectRoute.of(KEY));
    }

    @Test
    void routeLinksExternalLinksAndReplaysStayAsTheyAre() {
        StoredMediaLinks links = new StoredMediaLinks(SwitchableStorageFixtures.stable(StorageType.S3, bucket()));
        String replay = BUCKET_BASE + "/modl_instance/replays/r1.modlreplay";

        assertThat(links.current(StoredObjectRoute.of(KEY))).isEqualTo(StoredObjectRoute.of(KEY));
        assertThat(links.current("https://images.example.org/a.png")).isEqualTo("https://images.example.org/a.png");
        assertThat(links.current(replay)).isEqualTo(replay);
        assertThat(links.current("")).isEmpty();
    }

    @Test
    void storageLinksInsideTextMoveToTheRouteAndEverythingElseStays() {
        StoredMediaLinks links = new StoredMediaLinks(SwitchableStorageFixtures.recognizingFormerBases(
            SwitchableStorageFixtures.stable(StorageType.LOCAL, local()), List.of(FORMER_BASE)));
        String text = "See ![shot](" + FORMER_BASE + "/" + KEY + ") and " + FORMER_BASE + "/" + KEY
            + ". Also https://images.example.org/a.png";

        assertThat(links.inText(text)).isEqualTo("See ![shot](" + StoredObjectRoute.of(KEY) + ") and "
            + StoredObjectRoute.of(KEY) + ". Also https://images.example.org/a.png");
        assertThat(links.inText("no links here")).isEqualTo("no links here");
        assertThat(links.inTextIfPresent(null)).isNull();
    }

    @Test
    void linksInTextAreFoundWithoutTheirPunctuation() {
        String route = StoredObjectRoute.of(KEY);

        assertThat(StoredMediaLinks.linksIn("See ![shot](" + route + ") or https://images.example.org/a.png, then " + route + ". Bye"))
            .containsExactly(route, "https://images.example.org/a.png", route);
        assertThat(StoredMediaLinks.linksIn("no links here")).isEmpty();
    }

    @Test
    void storageLinksInsideAttachmentsAndAnswersMoveToTheRoute() {
        StoredMediaLinks links = new StoredMediaLinks(SwitchableStorageFixtures.recognizingFormerBases(
            SwitchableStorageFixtures.stable(StorageType.LOCAL, local()), List.of(FORMER_BASE)));
        Map<String, Object> attachment = new LinkedHashMap<>();
        attachment.put("url", FORMER_BASE + "/" + KEY);
        attachment.put("fileName", "shot.png");
        attachment.put("size", 12);
        Map<String, Object> answers = new LinkedHashMap<>();
        answers.put("evidence", List.of(FORMER_BASE + "/" + KEY));
        answers.put("details", null);

        assertThat(links.inList(List.of(attachment)))
            .containsExactly(Map.of("url", StoredObjectRoute.of(KEY), "fileName", "shot.png", "size", 12));
        assertThat(links.inMap(answers)).containsEntry("evidence", List.of(StoredObjectRoute.of(KEY)))
            .containsEntry("details", null);
        assertThat(links.inList(null)).isEmpty();
        assertThat(links.inMap(null)).isNull();
    }

    private static S3ObjectStorage bucket() {
        return new S3ObjectStorage(mock(S3Client.class), mock(S3Presigner.class), "modl", BUCKET_BASE, Clock.systemUTC(),
            new OperatorNotice());
    }

    private LocalObjectStorage local() {
        return new LocalObjectStorage(root, new UploadSigner(() -> "signing-key"), Clock.systemUTC());
    }
}
