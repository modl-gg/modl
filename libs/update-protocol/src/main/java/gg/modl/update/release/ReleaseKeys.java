package gg.modl.update.release;

import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class ReleaseKeys {
    public static final String RESOURCE = ReleaseKeysLayout.RESOURCE;
    public static final int KEY_ID_LENGTH = 16;

    private static final int MAX_RESOURCE_BYTES = 16 * 1024;
    private static final String COMMENT = "#";
    private static final String LINE_FORMAT = "\"<role> <base64 public key>\"";

    private final Map<String, ReleaseKey> keysById;

    private ReleaseKeys(Map<String, ReleaseKey> keysById) {
        this.keysById = Collections.unmodifiableMap(keysById);
    }

    public static ReleaseKeys bundled() {
        try (InputStream input = ReleaseKeys.class.getResourceAsStream(RESOURCE)) {
            if (input == null) {
                return new ReleaseKeys(new LinkedHashMap<String, ReleaseKey>());
            }
            return parse(new String(readAtMost(input), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("The bundled release keys could not be read", e);
        }
    }

    public static ReleaseKeys parse(String text) {
        Map<String, ReleaseKey> keys = new LinkedHashMap<String, ReleaseKey>();
        String[] lines = text.split("\n", -1);
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index].trim();
            if (line.isEmpty() || line.startsWith(COMMENT)) {
                continue;
            }
            ReleaseKey key = parseLine(line, index + 1);
            if (keys.put(key.id, key) != null) {
                throw new IllegalStateException("Line " + (index + 1) + " of the release keys lists the key " + key.id + " again");
            }
        }
        requireRoles(keys);
        return new ReleaseKeys(keys);
    }

    public static String keyId(byte[] der) {
        return Hex.encode(ArtifactFiles.newDigest().digest(der)).substring(0, KEY_ID_LENGTH);
    }

    public ReleaseKeys without(KeyRevocations recorded) {
        Map<String, ReleaseKey> kept = new LinkedHashMap<String, ReleaseKey>(keysById);
        for (String revoked : recorded.keys()) {
            if (role(revoked) != ReleaseKeyRole.RECOVERY || revocableBy(revoked, recorded.revokers(revoked))) {
                kept.remove(revoked);
            }
        }
        return new ReleaseKeys(kept);
    }

    public boolean isEmpty() {
        return keysById.isEmpty();
    }

    public boolean knows(String keyId) {
        return keysById.containsKey(keyId);
    }

    public Set<String> keyIds() {
        return keysById.keySet();
    }

    public Map<String, ReleaseKeyRole> roles() {
        Map<String, ReleaseKeyRole> roles = new LinkedHashMap<String, ReleaseKeyRole>();
        for (ReleaseKey key : keysById.values()) {
            roles.put(key.id, key.role);
        }
        return Collections.unmodifiableMap(roles);
    }

    public @Nullable ReleaseKeyRole role(String keyId) {
        ReleaseKey key = keysById.get(keyId);
        return key == null ? null : key.role;
    }

    public KeyRevocations revocationsHonored(Set<String> verifiedSigners, Set<String> requested) {
        Map<String, Set<String>> honored = new LinkedHashMap<String, Set<String>>();
        for (String revoked : requested) {
            Set<String> revokers = revokersOf(revoked, verifiedSigners);
            if (!revokers.isEmpty()) {
                honored.put(revoked, revokers);
            }
        }
        return KeyRevocations.of(honored);
    }

    Map<String, byte[]> publicKeys() {
        Map<String, byte[]> publicKeys = new LinkedHashMap<String, byte[]>();
        for (ReleaseKey key : keysById.values()) {
            publicKeys.put(key.id, key.der.clone());
        }
        return publicKeys;
    }

    byte @Nullable [] publicKey(String keyId) {
        ReleaseKey key = keysById.get(keyId);
        return key == null ? null : key.der.clone();
    }

    private boolean revocableBy(String revoked, Set<String> signers) {
        return !revokersOf(revoked, signers).isEmpty();
    }

    private Set<String> revokersOf(String revoked, Set<String> signers) {
        Set<String> revokers = new LinkedHashSet<String>();
        for (String signer : signers) {
            ReleaseKeyRole role = role(signer);
            if (role != null && role.countsRevocations() && !signer.equals(revoked)) {
                revokers.add(signer);
            }
        }
        return revokers;
    }

    private static ReleaseKey parseLine(String line, int number) {
        String[] parts = line.split("\\s+");
        if (parts.length != 2) {
            throw new IllegalStateException("Line " + number + " of the release keys is not " + LINE_FORMAT);
        }
        ReleaseKeyRole role = ReleaseKeyRole.named(parts[0]);
        if (role == null) {
            throw new IllegalStateException("Line " + number + " of the release keys has the role \"" + parts[0]
                + "\"; the roles are " + ReleaseKeyRole.names());
        }
        byte[] der = decode(parts[1], number);
        return new ReleaseKey(keyId(der), role, der);
    }

    private static void requireRoles(Map<String, ReleaseKey> keys) {
        if (keys.isEmpty()) {
            return;
        }
        for (ReleaseKeyRole role : ReleaseKeyRole.values()) {
            int count = count(keys, role);
            if (count > role.maxKeys()) {
                throw new IllegalStateException("The release keys list " + count + " " + role.token() + " keys; at most "
                    + role.maxKeys() + " " + (role.maxKeys() == 1 ? "is" : "are") + " allowed");
            }
        }
        if (count(keys, ReleaseKeyRole.RECOVERY) == 0) {
            throw new IllegalStateException("The release keys list no " + ReleaseKeyRole.RECOVERY.token()
                + " key; a file that lists keys needs one, so a stolen " + ReleaseKeyRole.SIGNING.token() + " key can be revoked");
        }
    }

    private static int count(Map<String, ReleaseKey> keys, ReleaseKeyRole role) {
        int count = 0;
        for (ReleaseKey key : keys.values()) {
            if (key.role == role) {
                count++;
            }
        }
        return count;
    }

    private static byte[] decode(String text, int number) {
        try {
            return Base64.getDecoder().decode(text);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Line " + number + " of the release keys does not end in a base64 public key", e);
        }
    }

    private static byte[] readAtMost(InputStream input) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int read;
        while ((read = input.read(chunk)) >= 0) {
            buffer.write(chunk, 0, read);
            if (buffer.size() > MAX_RESOURCE_BYTES) {
                throw new IOException("The release keys file is larger than " + MAX_RESOURCE_BYTES + " bytes");
            }
        }
        return buffer.toByteArray();
    }

    private static final class ReleaseKey {
        private final String id;
        private final ReleaseKeyRole role;
        private final byte[] der;

        private ReleaseKey(String id, ReleaseKeyRole role, byte[] der) {
            this.id = id;
            this.role = role;
            this.der = der;
        }
    }
}
