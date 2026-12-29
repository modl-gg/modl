package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.embedded.ReleaseDownloads.Remedy;
import gg.modl.minecraft.core.embedded.payload.PayloadArchives;
import gg.modl.minecraft.core.embedded.payload.VerifiedArchive;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.ArtifactMismatchException;
import gg.modl.update.release.ReleaseArtifact;
import gg.modl.update.release.ReleaseVerificationException;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateStateException;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.BooleanSupplier;

public final class ReleaseArtifacts {
    static final String ENVELOPE_PARTIAL_SUFFIX = ".download";

    private final ClassLoader pluginLoader;
    private final Path dropInDirectory;
    private final UpdateFiles files;
    private final ReleaseTrust trust;
    private final ReleaseDownloads downloads;
    private final PayloadArchives archives;
    private final PluginLogger logger;
    private volatile @Nullable PayloadPin pin;

    Path versionDirectory(ReleaseVersion version) {
        return files.versionDirectory(version);
    }

    ReleaseArtifacts(ClassLoader pluginLoader, Path dropInDirectory, UpdateFiles files, ReleaseTrust trust,
                     ReleaseDownloads downloads, PayloadArchives archives, PluginLogger logger) {
        this.pluginLoader = pluginLoader;
        this.dropInDirectory = dropInDirectory;
        this.files = files;
        this.trust = trust;
        this.downloads = downloads;
        this.archives = archives;
        this.logger = logger;
    }

    PayloadPin pin() {
        PayloadPin loaded = pin;
        if (loaded != null) return loaded;
        try {
            loaded = PayloadPin.bundledIn(pluginLoader);
        } catch (IOException invalid) {
            throw EmbeddedServerException.integrity(String.valueOf(invalid.getMessage()), invalid);
        }
        pin = loaded;
        return loaded;
    }

    ReleaseTrust trust() {
        return trust;
    }

    VerifiedArchive pinned(BooleanSupplier cancelled) throws UpdateStateException {
        PayloadPin pinned = pin();
        ReleaseArtifact artifact = pinned.artifact();
        Path dropIn = dropInDirectory.resolve(artifact.file());
        if (Files.isRegularFile(dropIn)) return dropIn(dropIn, pinned);
        Path own = files.artifactPath(pinned.version(), artifact.kind());
        Optional<VerifiedArchive> kept = ownFile(own, artifact, pinned.version());
        if (kept.isPresent()) return kept.get();
        if (offersUpdates()) requireListsPin(signedRelease(pinned.version(), false, Remedy.MANUAL, cancelled), pinned);
        downloads.archive(pinned.version(), artifact, own, Remedy.MANUAL, cancelled);
        return downloaded(own, artifact, pinned.version(), Remedy.MANUAL);
    }

    SignedRelease signedRelease(ReleaseVersion version, boolean installed, BooleanSupplier cancelled) throws UpdateStateException {
        return signedRelease(version, installed, Remedy.NETWORK, cancelled);
    }

    VerifiedArchive release(SignedRelease release, BooleanSupplier cancelled) {
        ReleaseVersion version = release.version();
        Optional<ReleaseArtifact> listed = release.manifest().artifact(ArtifactKind.EMBEDDED);
        if (!listed.isPresent()) {
            throw EmbeddedServerException.integrity("The modl " + version + " release lists no built-in panel archive. Replace"
                    + " the modl plugin jar with modl " + version + ".", null);
        }
        ReleaseArtifact artifact = listed.get();
        Path own = files.artifactPath(version, artifact.kind());
        Optional<VerifiedArchive> kept = ownFile(own, artifact, version);
        if (kept.isPresent()) return kept.get();
        downloads.archive(version, artifact, own, Remedy.NETWORK, cancelled);
        return downloaded(own, artifact, version, Remedy.NETWORK);
    }

    private boolean offersUpdates() {
        try {
            return trust.offersUpdates();
        } catch (IOException unreadable) {
            throw EmbeddedServerException.integrity(String.valueOf(unreadable.getMessage()), unreadable);
        }
    }

    private VerifiedArchive dropIn(Path dropIn, PayloadPin pinned) {
        try {
            return archives.open(dropIn, pinned.artifact(), pinned.version());
        } catch (ArtifactMismatchException mismatch) {
            throw EmbeddedServerException.integrity(dropIn + " does not match this modl plugin jar (" + mismatch.getMessage()
                    + "). Delete it so modl downloads it again, or replace it: "
                    + downloads.manualRemedy(pinned.version()), mismatch);
        } catch (IOException unreadable) {
            throw unreadableFile(dropIn, unreadable);
        }
    }

    private Optional<VerifiedArchive> ownFile(Path own, ReleaseArtifact artifact, ReleaseVersion version) {
        if (!Files.isRegularFile(own)) return Optional.empty();
        try {
            return Optional.of(archives.open(own, artifact, version));
        } catch (ArtifactMismatchException damaged) {
            logger.warning(own + " is damaged (" + damaged.getMessage() + "). modl downloads it again.");
            delete(own);
            return Optional.empty();
        } catch (IOException unreadable) {
            throw unreadableFile(own, unreadable);
        }
    }

    private VerifiedArchive downloaded(Path own, ReleaseArtifact artifact, ReleaseVersion version, Remedy remedy) {
        try {
            return archives.open(own, artifact, version);
        } catch (ArtifactMismatchException mismatch) {
            delete(own);
            throw EmbeddedServerException.integrity("The downloaded " + artifact.file() + " is not a usable modl " + version
                    + " archive (" + mismatch.getMessage() + "). " + remedy.text(downloads, version), mismatch);
        } catch (IOException unreadable) {
            throw unreadableFile(own, unreadable);
        }
    }

    private SignedRelease signedRelease(ReleaseVersion version, boolean installed, Remedy remedy, BooleanSupplier cancelled)
            throws UpdateStateException {
        Path envelope = files.envelope(version);
        Optional<SignedRelease> kept = ownEnvelope(envelope, version, installed);
        if (kept.isPresent()) return kept.get();
        byte[] downloaded;
        try {
            downloaded = downloads.envelope(version, envelope.resolveSibling(envelope.getFileName() + ENVELOPE_PARTIAL_SUFFIX), remedy,
                    cancelled);
        } catch (IOException unwritable) {
            throw unreadableFile(envelope, unwritable);
        }
        SignedRelease release;
        try {
            release = requireVersion(trust.verify(downloaded), version);
        } catch (UpdateStateException damagedState) {
            throw damagedState;
        } catch (ReleaseVerificationException | ArtifactMismatchException invalid) {
            throw EmbeddedServerException.integrity("The modl release at " + downloads.envelopeUrl(version) + " does not verify ("
                    + invalid.getMessage() + "). " + remedy.text(downloads, version), invalid);
        } catch (IOException unwritable) {
            throw unreadableFile(envelope, unwritable);
        }
        try {
            files.writeAtomically(envelope, downloaded);
        } catch (IOException unwritable) {
            throw unreadableFile(envelope, unwritable);
        }
        return release;
    }

    private Optional<SignedRelease> ownEnvelope(Path envelope, ReleaseVersion version, boolean installed)
            throws UpdateStateException {
        try {
            if (!Files.isRegularFile(envelope) || Files.size(envelope) > SignedRelease.MAX_ENVELOPE_BYTES) return Optional.empty();
            byte[] kept = Files.readAllBytes(envelope);
            return Optional.of(requireVersion(installed ? trust.verifyInstalled(kept) : trust.verify(kept), version));
        } catch (UpdateStateException damagedState) {
            throw damagedState;
        } catch (ReleaseVerificationException | ArtifactMismatchException damaged) {
            logger.warning(envelope + " does not verify (" + damaged.getMessage() + "). modl downloads it again.");
            delete(envelope);
            return Optional.empty();
        } catch (IOException unreadable) {
            throw unreadableFile(envelope, unreadable);
        }
    }

    private static SignedRelease requireVersion(SignedRelease release, ReleaseVersion version) throws ArtifactMismatchException {
        if (!release.version().equals(version)) {
            throw new ArtifactMismatchException("it is the release file of modl " + release.version() + ", not modl " + version);
        }
        return release;
    }

    private void requireListsPin(SignedRelease release, PayloadPin pinned) {
        Optional<ReleaseArtifact> listed = release.manifest().artifact(ArtifactKind.EMBEDDED);
        if (!listed.isPresent() || !listed.get().equals(pinned.artifact())) {
            throw EmbeddedServerException.integrity("The modl release at " + downloads.envelopeUrl(pinned.version())
                    + " does not list the " + pinned.artifact().file() + " this plugin jar pins. "
                    + downloads.manualRemedy(pinned.version()), null);
        }
    }

    private static EmbeddedServerException unreadableFile(Path file, IOException failure) {
        return EmbeddedServerException.acquisition("The built-in panel could not read or write " + file + " ("
                + failure.getMessage() + "). Free disk space or fix the permissions of " + file.getParent()
                + "; modl tries again on the next start.", failure);
    }

    private void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException inUse) {
            logger.debug("Could not remove " + file + ": " + inUse.getMessage());
        }
    }
}
