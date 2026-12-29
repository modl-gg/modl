package gg.modl.minecraft.core.embedded;

import com.alessiodp.libby.download.ArtifactDownloader;
import com.alessiodp.libby.download.IntegrityException;
import com.alessiodp.libby.download.LocalFileException;
import com.alessiodp.libby.download.TransferListener;
import gg.modl.minecraft.core.connection.config.ConnectionYaml;
import gg.modl.minecraft.core.embedded.payload.Megabytes;
import gg.modl.minecraft.core.util.Hex;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.ReleaseArtifact;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

final class ReleaseDownloads {
    private final Path dropInDirectory;
    private final Map<String, String> forwardedSwitches;
    private final ArtifactDownloader downloader;
    private final LongSupplier nanoClock;
    private final Runnable onProgress;
    private final String configPath;
    private final PluginLogger logger;
    private volatile @Nullable ReleaseSource source;

    ReleaseDownloads(Path dropInDirectory, Map<String, String> forwardedSwitches, ArtifactDownloader downloader,
                     LongSupplier nanoClock, Runnable onProgress, String configPath, PluginLogger logger) {
        this.dropInDirectory = dropInDirectory;
        this.forwardedSwitches = forwardedSwitches;
        this.downloader = downloader;
        this.nanoClock = nanoClock;
        this.onProgress = onProgress;
        this.configPath = configPath;
        this.logger = logger;
    }

    void archive(ReleaseVersion version, ReleaseArtifact artifact, Path target, Remedy remedy, BooleanSupplier cancelled) {
        String url = source().fileUrl(version, artifact.file());
        logger.info("Downloading the built-in panel (" + artifact.file() + ", " + Megabytes.of(artifact.size()) + ") from "
                + url + ".");
        fetch(artifact.file(), url, Hex.decode(artifact.sha256()), artifact.size(), target, remedy.text(this, version),
                new ArchiveDownloadProgress(logger, nanoClock, onProgress, cancelled, artifact.size()));
    }

    byte[] envelope(ReleaseVersion version, Path partial, Remedy remedy, BooleanSupplier cancelled) throws IOException {
        String url = envelopeUrl(version);
        try {
            fetch(SignedRelease.ENVELOPE_FILE, url, null, SignedRelease.MAX_ENVELOPE_BYTES, partial,
                    remedy.text(this, version), silent(cancelled));
            return Files.readAllBytes(partial);
        } finally {
            Files.deleteIfExists(partial);
        }
    }

    String envelopeUrl(ReleaseVersion version) {
        return source().fileUrl(version, SignedRelease.ENVELOPE_FILE);
    }

    String manualRemedy(ReleaseVersion version) {
        String file = ArtifactKind.EMBEDDED.fileName(version);
        return "Download " + source().fileUrl(version, file) + " by hand (for a plugin jar you built yourself, take " + file
                + " from the same build's dist folder) and put it in " + dropInDirectory + ", or set "
                + ConnectionYaml.EMBEDDED_DOWNLOAD_URL + " in " + configPath + " to a mirror of the modl releases.";
    }

    String networkRemedy() {
        return "This server needs outbound HTTPS access to " + source().host() + ", or set "
                + ConnectionYaml.EMBEDDED_DOWNLOAD_URL + " in " + configPath + " to a mirror of the modl releases; modl tries"
                + " again on the next start.";
    }

    private ReleaseSource source() {
        ReleaseSource resolved = source;
        if (resolved == null) {
            resolved = ReleaseSource.of(forwardedSwitches);
            source = resolved;
        }
        return resolved;
    }

    private void fetch(String file, String url, byte @Nullable [] sha256, long size, Path target, String remedy,
                       TransferListener listener) {
        try {
            downloader.download(file, Collections.singletonList(url), sha256, size, target, listener);
        } catch (LocalFileException unwritable) {
            throw EmbeddedServerException.acquisition("The built-in panel could not save " + file + " ("
                    + unwritable.getMessage() + "). Free disk space or fix the permissions of " + target.getParent()
                    + "; modl tries again on the next start.", unwritable);
        } catch (IntegrityException corrupt) {
            throw EmbeddedServerException.integrity("The download of " + file + " from " + url + " is not the published file ("
                    + corrupt.getMessage() + "). " + remedy, corrupt);
        } catch (IOException failed) {
            throw EmbeddedServerException.acquisition("The built-in panel could not download " + file + " from " + url + " ("
                    + failed.getMessage() + "). " + remedy, failed);
        }
    }

    private TransferListener silent(BooleanSupplier cancelled) {
        return attemptBytes -> {
            if (cancelled.getAsBoolean()) throw new CancellationException("The built-in panel start was cancelled");
            onProgress.run();
        };
    }

    enum Remedy {
        MANUAL,
        NETWORK;

        String text(ReleaseDownloads downloads, ReleaseVersion version) {
            return this == MANUAL ? downloads.manualRemedy(version) : downloads.networkRemedy();
        }
    }
}
