package gg.modl.backend.media;

import static gg.modl.backend.database.jooq.Tables.STORAGE_FILES;
import static gg.modl.backend.database.jooq.Tables.STORAGE_RESERVATIONS;

import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.media.share.PublicMediaFiles;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ConfirmedStorageTotal;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.UnattachedUploadProperties;
import gg.modl.backend.storage.UploadLimits;
import gg.modl.backend.storage.repository.JooqStorageFileRepository;
import gg.modl.backend.storage.repository.JooqStorageReservationRepository;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.storage.service.StorageMetadataService;
import gg.modl.backend.storage.service.UploadAttachments;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.springframework.util.unit.DataSize;

public final class MediaStorageFixture {
    private final SqlTestDatabase database;
    private final InMemoryObjectStorage objects = new InMemoryObjectStorage();
    private final ConfirmedStorageTotal total;
    private final StorageLimitPolicy limits;
    private final StorageMetadataService metadata;
    private final StorageDeletionService deletion;

    public MediaStorageFixture(SqlTestDatabase database) {
        this.database = database;
        JooqStorageFileRepository files = new JooqStorageFileRepository(database.dsl(), database.dialect(), database.unitOfWork(),
            database.insertIfAbsent());
        JooqStorageReservationRepository reservations = new JooqStorageReservationRepository(database.dsl(), database.unitOfWork());
        total = new ConfirmedStorageTotal(files);
        limits = new StorageLimitPolicy(UploadLimits.of(100, 0, 0), total, files, reservations, objects, database.unitOfWork(),
            database.clock(), new BucketPool(), DataSize.ofMegabytes(512), Duration.ofHours(6));
        metadata = new StorageMetadataService(files, reservations, total, database.unitOfWork(), database.clock(),
            new UploadAttachments(files, new UnattachedUploadProperties(Duration.ofHours(24)), database.clock()));
        deletion = new StorageDeletionService(files, reservations, objects, total, database.unitOfWork(), database.clock(), List.of());
    }

    public InMemoryObjectStorage objects() {
        return objects;
    }

    public StorageLimitPolicy limits() {
        return limits;
    }

    public StorageMetadataService metadata() {
        return metadata;
    }

    public StorageDeletionService deletion() {
        return deletion;
    }

    public PublicMediaFiles publicFiles() {
        return new PublicMediaFiles(objects, limits, metadata, deletion);
    }

    public long totalBytes() {
        return total.bytes();
    }

    public void store(Server server, String key, byte[] content) {
        limits.reserve(key, content.length, limits.uploadDeadline());
        objects.put(key, content);
        metadata.confirmUpload(server, key, content.length, StoredObject.DEFAULT_CONTENT_TYPE);
    }

    public Set<String> recordedKeys() {
        return database.dsl().select(STORAGE_FILES.STORAGE_KEY).from(STORAGE_FILES).fetchSet(STORAGE_FILES.STORAGE_KEY);
    }

    public Set<String> reservedKeys() {
        return database.dsl().select(STORAGE_RESERVATIONS.STORAGE_KEY).from(STORAGE_RESERVATIONS)
            .fetchSet(STORAGE_RESERVATIONS.STORAGE_KEY);
    }
}
