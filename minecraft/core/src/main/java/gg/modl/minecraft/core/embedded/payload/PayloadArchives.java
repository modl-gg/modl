package gg.modl.minecraft.core.embedded.payload;

import gg.modl.minecraft.core.embedded.OwnedDirectories;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.release.ArtifactMismatchException;
import gg.modl.update.release.ReleaseArtifact;
import gg.modl.update.state.VerifiedCopy;
import gg.modl.update.version.ReleaseVersion;

import java.io.IOException;
import java.nio.file.Path;

public final class PayloadArchives {
    private final OwnedDirectories directories;
    private final ServerLibraryDownloader downloader;
    private final Path runDirectory;
    private final PluginLogger logger;

    public PayloadArchives(OwnedDirectories directories, ServerLibraryDownloader downloader, Path runDirectory, PluginLogger logger) {
        this.directories = directories;
        this.downloader = downloader;
        this.runDirectory = runDirectory;
        this.logger = logger;
    }

    public VerifiedArchive open(Path zip, ReleaseArtifact artifact, ReleaseVersion version) throws IOException {
        VerifiedCopy copy = VerifiedCopy.of(zip, artifact, runDirectory);
        try {
            EmbeddedPayload payload = readable(copy.file(), version, zip);
            return new VerifiedArchive(payload, copy);
        } catch (IOException | RuntimeException invalid) {
            copy.close();
            throw invalid;
        }
    }

    private EmbeddedPayload readable(Path copy, ReleaseVersion version, Path zip) throws ArtifactMismatchException {
        String contained;
        EmbeddedPayload payload;
        try {
            payload = new EmbeddedPayload(PayloadSource.archive(copy), directories, downloader, logger);
            contained = payload.version();
        } catch (IOException unreadable) {
            throw new ArtifactMismatchException(zip.getFileName() + " is not a modl server archive (" + unreadable.getMessage() + ")");
        }
        if (!version.toString().equals(contained)) {
            throw new ArtifactMismatchException(zip.getFileName() + " contains modl " + contained + ", not modl " + version);
        }
        return payload;
    }
}
