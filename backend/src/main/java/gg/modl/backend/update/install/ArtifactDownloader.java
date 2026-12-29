package gg.modl.backend.update.install;

import gg.modl.backend.infrastructure.disk.DurableFiles;
import gg.modl.backend.update.UpdateProperties;
import gg.modl.backend.update.check.ReleaseHttpClient;
import gg.modl.update.release.ArtifactFiles;
import gg.modl.update.release.ArtifactMismatchException;
import gg.modl.update.release.ReleaseArtifact;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.UpdateFiles;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.function.IntConsumer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ArtifactDownloader {
    static final Duration BUDGET = Duration.ofMinutes(15);
    private static final String PARTIAL_SUFFIX = ".partial";
    private static final int COMPLETE = 100;

    private final ReleaseHttpClient http;
    private final UpdateProperties properties;

    public Path download(UpdateFiles files, SignedRelease release, ReleaseArtifact artifact, IntConsumer percent) throws IOException {
        Path target = files.artifactPath(release.version(), artifact.kind());
        Files.createDirectories(files.versionDirectory(release.version()));
        if (isDownloaded(target, artifact)) {
            files.writeAtomically(files.envelope(release.version()), release.envelope());
            percent.accept(COMPLETE);
            return target;
        }
        Path partial = target.resolveSibling(target.getFileName() + PARTIAL_SUFFIX);
        URI source = URI.create(properties.releases().file(release.version(), artifact.file()));
        String sha256;
        try {
            sha256 = http.download(source, partial, artifact.size(), BUDGET,
                written -> percent.accept((int) Math.min(COMPLETE, written * COMPLETE / artifact.size())));
        } catch (IOException e) {
            Files.deleteIfExists(partial);
            throw e;
        }
        if (!sha256.equals(artifact.sha256())) {
            Files.deleteIfExists(partial);
            throw new ArtifactMismatchException("The download of " + artifact.file() + " does not match the SHA-256 the release lists");
        }
        DurableFiles.replace(partial, target);
        files.writeAtomically(files.envelope(release.version()), release.envelope());
        return target;
    }

    private static boolean isDownloaded(Path target, ReleaseArtifact artifact) throws IOException {
        if (!Files.isRegularFile(target)) {
            return false;
        }
        try {
            ArtifactFiles.requireMatches(target, artifact);
            return true;
        } catch (ArtifactMismatchException outdated) {
            return false;
        }
    }
}
