package gg.modl.backend.hostedimport.storage;

import gg.modl.backend.hostedimport.archive.HostedArchive;
import gg.modl.backend.hostedimport.archive.VerifiedEntryStream;
import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.storage.ConfirmedStorageTotal;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitExceededException;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.StoredObjectExistsException;
import gg.modl.backend.storage.UploadLimits;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ImportedFileWriter {
    private final ObjectStorage objectStorage;
    private final UploadLimits uploadLimits;
    private final ConfirmedStorageTotal confirmedStorageTotal;

    public Outcome write(HostedArchive archive, ImportedKeyPlan.PlannedObject planned, long pendingBytes) {
        String key = planned.localKey();
        long size = planned.source().size();
        Optional<StoredObject> existing = stat(key);
        if (existing.isPresent()) {
            return holds(existing.get(), planned) ? Outcome.ALREADY_STORED : Outcome.CONFLICT;
        }
        if (uploadLimits.limitsTotalStorage()
            && confirmedStorageTotal.bytes() + pendingBytes + size > uploadLimits.maxStorageBytes()) {
            throw new ImportFailure(ImportReason.STORAGE_LIMIT);
        }
        try (VerifiedEntryStream source = archive.open(planned.source().path(), size, planned.source().sha256())) {
            store(key, source, size, planned.contentType());
            verifyOrRemove(key, source);
            return Outcome.WRITTEN;
        } catch (StoredObjectExistsException e) {
            return Outcome.CONFLICT;
        } catch (IOException e) {
            throw new ImportFailure(ImportReason.ARCHIVE_MISSING, e);
        }
    }

    public <T> Optional<T> readStored(ImportedKeyPlan.PlannedObject planned, StoredReader<T> reader) {
        return stat(planned.localKey()).flatMap(existing -> readIfHeld(existing, planned, reader));
    }

    private boolean holds(StoredObject existing, ImportedKeyPlan.PlannedObject planned) {
        return readIfHeld(existing, planned, stored -> Boolean.TRUE).isPresent();
    }

    private <T> Optional<T> readIfHeld(StoredObject existing, ImportedKeyPlan.PlannedObject planned, StoredReader<T> reader) {
        if (existing.size() != planned.source().size()) {
            return Optional.empty();
        }
        MessageDigest digest = sha256();
        T result;
        try (InputStream stored = objectStorage.read(planned.localKey())) {
            DigestInputStream digesting = new DigestInputStream(stored, digest);
            result = reader.read(new KeptOpen(digesting));
            digesting.transferTo(OutputStream.nullOutputStream());
        } catch (IOException | UncheckedIOException e) {
            throw new ImportFailure(ImportReason.STORAGE_UNAVAILABLE, e);
        } catch (ImportFailure e) {
            throw e;
        } catch (RuntimeException e) {
            log.debug("An existing object could not be read back for comparison", e);
            return Optional.empty();
        }
        boolean held = planned.source().sha256().equals(HexFormat.of().formatHex(digest.digest()));
        return held ? Optional.of(result) : Optional.empty();
    }

    private void store(String key, InputStream source, long size, String contentType) {
        try {
            objectStorage.write(key, source, size, contentType);
        } catch (StoredObjectExistsException | ImportFailure e) {
            throw e;
        } catch (StorageLimitExceededException e) {
            throw new ImportFailure(ImportReason.STORAGE_LIMIT, e);
        } catch (RuntimeException e) {
            throw new ImportFailure(ImportReason.STORAGE_UNAVAILABLE, e);
        }
    }

    private void verifyOrRemove(String key, VerifiedEntryStream source) throws IOException {
        try {
            source.drainAndVerify();
        } catch (ImportFailure e) {
            objectStorage.delete(key);
            throw e;
        }
    }

    private Optional<StoredObject> stat(String key) {
        try {
            return objectStorage.stat(key);
        } catch (RuntimeException e) {
            throw new ImportFailure(ImportReason.STORAGE_UNAVAILABLE, e);
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    @FunctionalInterface
    public interface StoredReader<T> {
        T read(InputStream stored) throws IOException;
    }

    private static final class KeptOpen extends FilterInputStream {
        private KeptOpen(InputStream in) {
            super(in);
        }

        @Override
        public void close() {
        }
    }

    public enum Outcome {
        WRITTEN,
        ALREADY_STORED,
        CONFLICT
    }
}
