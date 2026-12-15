package gg.modl.update;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class ReleaseEnvelopeCheck {
    private static final Set<String> ARGUMENTS = Set.of("version", "envelope", "keys", "payload", "artifacts", "image-jars", "image-digest");

    private ReleaseEnvelopeCheck() {
    }

    public static void main(String[] args) {
        System.exit(ReleaseTools.run(ReleaseEnvelopeCheck::check, args, System.out, System.err));
    }

    static String check(String[] args) throws ReleaseToolException, ReleaseVerificationException, IOException {
        ToolArguments arguments = ToolArguments.parse(args, ARGUMENTS);
        ReleaseVersion version = arguments.version("version");
        Path envelopeFile = arguments.path("envelope");
        byte[] envelope = Files.readAllBytes(envelopeFile);
        ReleaseKeys keys = keys(arguments.path("keys"));
        SignedRelease release = SignedRelease.verify(envelope, keys);
        requireNoRevokedSigner(release);
        requireEveryListedSignature(release, keys);
        requireSigningKey(release, keys);
        requireHonoredRevocations(release);
        ReleaseManifest manifest = release.manifest();
        if (!manifest.version().equals(version)) {
            throw new ReleaseToolException(envelopeFile + " is the release of modl " + manifest.version() + ", not " + version);
        }
        requireReviewedPayload(envelope, arguments.path("payload"));
        Path artifacts = arguments.path("artifacts");
        List<String> checked = new ArrayList<>();
        for (ArtifactKind kind : ArtifactKind.values()) {
            ReleaseArtifact artifact = listed(manifest, kind);
            ArtifactFiles.requireMatches(artifacts.resolve(artifact.file()), artifact);
            checked.add(artifact.file());
        }
        String imageJars = arguments.optional("image-jars");
        if (imageJars != null) {
            checked.addAll(requireServerCopies(Path.of(imageJars), listed(manifest, ArtifactKind.SERVER)));
        }
        requireImageDigest(manifest, arguments.optional("image-digest"));
        return "The release of modl " + version + " is signed by " + signers(release, keys) + revocations(manifest)
            + " and matches " + String.join(", ", checked);
    }

    private static void requireEveryListedSignature(SignedRelease release, ReleaseKeys keys) throws ReleaseToolException {
        for (String signer : release.signerKeyIds()) {
            if (keys.knows(signer) && !release.verifiedKeyIds().contains(signer)) {
                throw new ReleaseToolException("The release carries a signature by " + signer + " that does not verify; sign the reviewed manifest again");
            }
        }
    }

    private static void requireSigningKey(SignedRelease release, ReleaseKeys keys) throws ReleaseToolException {
        for (Map.Entry<String, ReleaseKeyRole> key : keys.roles().entrySet()) {
            if (key.getValue() == ReleaseKeyRole.SIGNING && release.verifiedKeyIds().contains(key.getKey())) {
                return;
            }
        }
        throw new ReleaseToolException("The release is not signed by the " + ReleaseKeyRole.SIGNING.token()
            + " key of the release keys; MODL_RELEASE_SIGNING_KEY must hold the private half of the listed " + ReleaseKeyRole.SIGNING.token() + " key");
    }

    private static void requireNoRevokedSigner(SignedRelease release) throws ReleaseToolException {
        Set<String> revokedSigners = new TreeSet<>(release.signerKeyIds());
        revokedSigners.retainAll(release.manifest().revokedKeys());
        if (!revokedSigners.isEmpty()) {
            throw new ReleaseToolException("The release is signed by " + String.join(", ", revokedSigners)
                + ", which it revokes; sign it with the new " + ReleaseKeyRole.SIGNING.token() + " key");
        }
    }

    private static void requireHonoredRevocations(SignedRelease release) throws ReleaseToolException {
        Set<String> ignored = new TreeSet<>(release.manifest().revokedKeys());
        ignored.removeAll(release.honoredRevocations().keys());
        if (!ignored.isEmpty()) {
            throw new ReleaseToolException("The release revokes " + String.join(", ", ignored) + ", but carries no "
                + ReleaseKeyRole.RECOVERY.token() + " signature that may revoke it, so every install would ignore the revocation");
        }
    }

    private static String signers(SignedRelease release, ReleaseKeys keys) {
        List<String> signers = new ArrayList<>();
        for (Map.Entry<String, ReleaseKeyRole> key : keys.roles().entrySet()) {
            if (release.verifiedKeyIds().contains(key.getKey())) {
                signers.add(key.getKey() + " (" + key.getValue().token() + ")");
            }
        }
        return String.join(", ", signers);
    }

    private static String revocations(ReleaseManifest manifest) {
        return manifest.revokedKeys().isEmpty() ? "" : ", revokes " + String.join(", ", new TreeSet<>(manifest.revokedKeys()));
    }

    private static ReleaseKeys keys(Path file) throws IOException, ReleaseToolException {
        ReleaseKeys keys = ReleaseKeys.parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        if (keys.isEmpty()) {
            throw new ReleaseToolException(file + " lists no release keys");
        }
        return keys;
    }

    private static void requireReviewedPayload(byte[] envelope, Path reviewed) throws IOException, ReleaseToolException {
        Object payload = Json.readObject(envelope).get("payload");
        if (!(payload instanceof String signed) || !Arrays.equals(Base64.getDecoder().decode(signed), Files.readAllBytes(reviewed))) {
            throw new ReleaseToolException("The signed payload is not the reviewed manifest " + reviewed);
        }
    }

    private static ReleaseArtifact listed(ReleaseManifest manifest, ArtifactKind kind) throws ReleaseToolException {
        return manifest.artifact(kind)
            .orElseThrow(() -> new ReleaseToolException("The release lists no " + kind.manifestKey() + " artifact"));
    }

    private static List<String> requireServerCopies(Path directory, ReleaseArtifact server) throws IOException, ReleaseToolException {
        List<Path> copies;
        try (Stream<Path> files = Files.list(directory)) {
            copies = files.filter(Files::isRegularFile).sorted().collect(Collectors.toList());
        }
        if (copies.isEmpty()) {
            throw new ReleaseToolException(directory + " holds no server jar taken from the image");
        }
        List<String> names = new ArrayList<>();
        for (Path copy : copies) {
            if (Files.size(copy) != server.size() || !ArtifactFiles.sha256(copy).equals(server.sha256())) {
                throw new ReleaseToolException(copy + " is not the signed " + server.file());
            }
            names.add(directory.relativize(copy).toString());
        }
        return names;
    }

    private static void requireImageDigest(ReleaseManifest manifest, @Nullable String expected) throws ReleaseToolException {
        if (expected != null && !expected.equals(manifest.imageDigest())) {
            throw new ReleaseToolException("The release names the image " + manifest.imageDigest() + ", not " + expected);
        }
    }
}
