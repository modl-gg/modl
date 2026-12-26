package gg.modl.backend.replay.share;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.media.upload.MediaValidationGate;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.minecraft.replay.format.ReplayFormatException;
import gg.modl.minecraft.replay.format.ReplayLimits;
import gg.modl.minecraft.replay.format.ReplayPublicCopy;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ReplayPublicFiles {
    private final ObjectStorage objectStorage;
    private final MediaValidationGate validationGate;

    public byte[] publicCopy(ReplayDocument replay) {
        String sourceKey = replay.completedStorageKey().orElseThrow(ReplayShareService::replayNotFound);
        MediaValidationGate.Permit permit = enterGate();
        try {
            return copy(replay.getId(), sourceKey);
        } finally {
            permit.close();
        }
    }

    private byte[] copy(String replayId, String sourceKey) {
        CappedOutput copy = new CappedOutput();
        try (InputStream source = objectStorage.read(sourceKey)) {
            ReplayPublicCopy.write(source, copy);
            return copy.content.toByteArray();
        } catch (ReplayFormatException e) {
            log.warn("Replay {} has no public copy and cannot be shared: {}", replayId, e.getMessage());
            throw ReplayShareService.replayNotFound();
        } catch (ResourceNotFoundException e) {
            log.warn("Replay {} cannot be shared because its file is missing", replayId);
            throw ReplayShareService.replayNotFound();
        } catch (IOException e) {
            throw new UncheckedIOException("The replay could not be read", e);
        }
    }

    private MediaValidationGate.Permit enterGate() {
        try {
            return validationGate.enter();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting to prepare a shared replay", e);
        }
    }

    private static final class CappedOutput extends OutputStream {
        private final ByteArrayOutputStream content = new ByteArrayOutputStream();

        @Override
        public void write(int value) throws IOException {
            requireRoomFor(1);
            content.write(value);
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            requireRoomFor(length);
            content.write(bytes, offset, length);
        }

        private void requireRoomFor(int length) throws ReplayFormatException {
            if (length > ReplayLimits.MAX_COMPRESSED_BYTES - content.size()) {
                throw new ReplayFormatException("the copy is larger than a replay file may be");
            }
        }
    }
}
