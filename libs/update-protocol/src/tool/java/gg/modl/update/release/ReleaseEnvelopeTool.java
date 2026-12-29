package gg.modl.update.release;

import gg.modl.update.release.SignedRelease.EnvelopeSignature;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class ReleaseEnvelopeTool {
    private static final Set<String> ARGUMENTS = Set.of("payload", "signatures", "keys", "output");
    private static final ReleaseKeyRole LEGACY_PAIR_ROLE = ReleaseKeyRole.RECOVERY;
    private static final String LINE_FORMAT = "\"<key id> <base64 signature>\"";

    private ReleaseEnvelopeTool() {
    }

    public static void main(String[] args) {
        System.exit(ReleaseTools.run(ReleaseEnvelopeTool::write, args, System.out, System.err));
    }

    static String write(String[] args) throws ReleaseToolException, IOException {
        ToolArguments arguments = ToolArguments.parse(args, ARGUMENTS);
        byte[] payload = Files.readAllBytes(arguments.path("payload"));
        ReleaseKeys keys = ReleaseTools.releaseKeys(arguments.path("keys"));
        List<EnvelopeSignature> signatures = legacyPairFirst(signatures(arguments.path("signatures"), keys), keys);
        Path output = arguments.path("output");
        Path parent = output.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.write(output, SignedRelease.assemble(payload, signatures));
        List<String> signers = new ArrayList<>();
        for (EnvelopeSignature signature : signatures) {
            signers.add(signature.keyId());
        }
        return "Wrote " + output + " signed by " + String.join(", ", signers);
    }

    private static List<EnvelopeSignature> signatures(Path file, ReleaseKeys keys) throws IOException, ReleaseToolException {
        List<EnvelopeSignature> signatures = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (line.isEmpty()) {
                continue;
            }
            String place = "Line " + (index + 1) + " of " + file;
            String[] fields = line.split(" ", -1);
            if (fields.length != 2) {
                throw new ReleaseToolException(place + " is not " + LINE_FORMAT);
            }
            String keyId = fields[0];
            if (!keys.knows(keyId)) {
                throw new ReleaseToolException(place + " names " + keyId + ", which is not a release key");
            }
            if (!seen.add(keyId)) {
                throw new ReleaseToolException(place + " repeats the signature of " + keyId);
            }
            signatures.add(EnvelopeSignature.ed25519(keyId, decode(fields[1], place)));
        }
        if (signatures.isEmpty()) {
            throw new ReleaseToolException(file + " holds no signature");
        }
        return signatures;
    }

    private static byte[] decode(String signature, String place) throws ReleaseToolException {
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(signature);
        } catch (IllegalArgumentException e) {
            throw new ReleaseToolException(place + " does not end in a base64 signature");
        }
        if (decoded.length == 0) {
            throw new ReleaseToolException(place + " does not end in a base64 signature");
        }
        return decoded;
    }

    private static List<EnvelopeSignature> legacyPairFirst(List<EnvelopeSignature> signatures, ReleaseKeys keys) {
        List<EnvelopeSignature> ordered = new ArrayList<>();
        for (EnvelopeSignature signature : signatures) {
            if (keys.role(signature.keyId()) == LEGACY_PAIR_ROLE) {
                ordered.add(signature);
            }
        }
        for (EnvelopeSignature signature : signatures) {
            if (keys.role(signature.keyId()) != LEGACY_PAIR_ROLE) {
                ordered.add(signature);
            }
        }
        return ordered;
    }
}
