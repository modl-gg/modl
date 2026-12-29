package gg.modl.minecraft.core.selfupdate;

import com.alessiodp.libby.download.ArtifactDownloader;
import com.alessiodp.libby.download.IntegrityException;
import com.alessiodp.libby.download.LocalFileException;
import com.alessiodp.libby.download.TransferListener;
import gg.modl.minecraft.core.embedded.ReleaseSource;
import gg.modl.minecraft.core.util.Hex;
import gg.modl.minecraft.core.util.Throwables;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.release.ArtifactFiles;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.ReleaseArtifact;
import gg.modl.update.release.ReleaseVerificationException;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

final class ReleaseJars {
    private static final String ENVELOPE_PARTIAL_SUFFIX = ".download";

    private final UpdateFiles files;
    private final ReleaseTrust trust;
    private final ArtifactKind kind;
    private final ArtifactDownloader downloader;
    private final BooleanSupplier stopping;

    ReleaseJars(UpdateFiles files, ReleaseTrust trust, ArtifactKind kind, ArtifactDownloader downloader, BooleanSupplier stopping) {
        this.files = files;
        this.trust = trust;
        this.kind = kind;
        this.downloader = downloader;
        this.stopping = stopping;
    }

    boolean signedUpdatesOnly() {
        try {
            return trust.offersUpdates();
        } catch (IOException unreadable) {
            return false;
        }
    }

    SignedRelease release(ReleaseVersion version, ReleaseSource source) throws SelfUpdateException {
        Optional<SignedRelease> kept = keptRelease(version);
        if (kept.isPresent()) return kept.get();
        Path envelope = files.envelope(version);
        Path partial = envelope.resolveSibling(envelope.getFileName() + ENVELOPE_PARTIAL_SUFFIX);
        String url = source.fileUrl(version, SignedRelease.ENVELOPE_FILE);
        try {
            download(SignedRelease.ENVELOPE_FILE, url, null, SignedRelease.MAX_ENVELOPE_BYTES, partial);
            byte[] downloaded = Files.readAllBytes(partial);
            SignedRelease release = verified(downloaded, version, url);
            files.writeAtomically(envelope, downloaded);
            return release;
        } catch (IOException unwritable) {
            throw DiskProblem.of(envelope, unwritable);
        } finally {
            JarCopy.discard(partial);
        }
    }

    JarFileToPlace jar(SignedRelease release, ReleaseSource source) throws SelfUpdateException {
        ReleaseArtifact artifact = artifactOf(release);
        Path jar = files.artifactPath(release.version(), kind);
        if (!matches(jar, artifact)) {
            JarCopy.discard(jar);
            download(artifact.file(), source.fileUrl(release.version(), artifact.file()), Hex.decode(artifact.sha256()),
                    artifact.size(), jar);
        }
        return new JarFileToPlace(jar, artifact.sha256());
    }

    long bytesToWrite(SignedRelease release) throws SelfUpdateException {
        ReleaseArtifact artifact = artifactOf(release);
        boolean downloaded = matches(files.artifactPath(release.version(), kind), artifact);
        return downloaded ? artifact.size() : 2 * artifact.size();
    }

    private ReleaseArtifact artifactOf(SignedRelease release) throws SelfUpdateException {
        Optional<ReleaseArtifact> listed = release.manifest().artifact(kind);
        if (!listed.isPresent()) {
            throw new SelfUpdateException(PluginUpdateProblem.SERVER_UNSUPPORTED, "the release has no " + kind.fileName(release.version()));
        }
        return listed.get();
    }

    private Optional<SignedRelease> keptRelease(ReleaseVersion version) {
        Path envelope = files.envelope(version);
        try {
            if (!Files.isRegularFile(envelope) || Files.size(envelope) > SignedRelease.MAX_ENVELOPE_BYTES) return Optional.empty();
            SignedRelease release = trust.verify(Files.readAllBytes(envelope));
            if (release.version().equals(version)) return Optional.of(release);
        } catch (IOException | ReleaseVerificationException unusable) {
            JarCopy.discard(envelope);
            return Optional.empty();
        }
        JarCopy.discard(envelope);
        return Optional.empty();
    }

    private SignedRelease verified(byte[] envelope, ReleaseVersion version, String url) throws SelfUpdateException {
        SignedRelease release;
        try {
            release = trust.verify(envelope);
        } catch (ReleaseVerificationException | IOException invalid) {
            throw new SelfUpdateException(PluginUpdateProblem.RELEASE_REJECTED, url + " does not verify ("
                    + Throwables.describe(invalid) + ")", invalid);
        }
        if (!release.version().equals(version)) {
            throw new SelfUpdateException(PluginUpdateProblem.RELEASE_REJECTED, url + " is the release file of modl " + release.version());
        }
        return release;
    }

    private static boolean matches(Path jar, ReleaseArtifact artifact) {
        try {
            ArtifactFiles.requireMatches(jar, artifact);
            return true;
        } catch (IOException missingOrDamaged) {
            return false;
        }
    }

    private void download(String name, String url, byte @Nullable [] sha256, long size, Path target) throws SelfUpdateException {
        TransferListener listener = transferred -> {
            if (stopping.getAsBoolean()) throw new CancellationException("The server is stopping");
        };
        try {
            downloader.download(name, Collections.singletonList(url), sha256, size, target, listener);
        } catch (LocalFileException unwritable) {
            throw DiskProblem.of(target, unwritable);
        } catch (IntegrityException corrupt) {
            throw new SelfUpdateException(PluginUpdateProblem.RELEASE_REJECTED, url + " is not the published file ("
                    + corrupt.getMessage() + ")", corrupt);
        } catch (IOException failed) {
            throw new SelfUpdateException(PluginUpdateProblem.DOWNLOAD_FAILED, "the download from " + url + " failed ("
                    + failed.getMessage() + ")", failed);
        }
    }
}
