package gg.modl.backend.infrastructure.disk;

import gg.modl.backend.update.commit.InstanceCommittedEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class StaleUploadParts {
    private static final Duration LONGEST_UPLOAD = Duration.ofHours(1);

    private final Path directory;
    private final Clock clock;

    public StaleUploadParts(@Value("${spring.servlet.multipart.location}") Path directory, Clock clock) {
        this.directory = directory;
        this.clock = clock;
    }

    @EventListener(InstanceCommittedEvent.class)
    public void deleteLeftovers() {
        if (!Files.isDirectory(directory)) {
            return;
        }
        Instant oldestInUse = clock.instant().minus(LONGEST_UPLOAD);
        try {
            for (Path part : parts()) {
                deleteWhenOlderThan(oldestInUse, part);
            }
        } catch (IOException e) {
            log.warn("The unfinished uploads in {} could not be cleaned up", directory, e);
        }
    }

    private List<Path> parts() throws IOException {
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.filter(Files::isRegularFile).toList();
        }
    }

    private static void deleteWhenOlderThan(Instant oldestInUse, Path part) throws IOException {
        try {
            if (Files.getLastModifiedTime(part).toInstant().isBefore(oldestInUse)) {
                Files.deleteIfExists(part);
            }
        } catch (NoSuchFileException finishedMeanwhile) {
            log.debug("The upload part {} is already gone", part);
        }
    }
}
