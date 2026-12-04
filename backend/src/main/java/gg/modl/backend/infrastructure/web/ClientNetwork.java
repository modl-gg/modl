package gg.modl.backend.infrastructure.web;

public record ClientNetwork(String key, boolean identified) {
    private static final String UNKNOWN_PEER = "unknown";

    public static ClientNetwork identifiedBy(String key) {
        return new ClientNetwork(key, true);
    }

    public static ClientNetwork unidentifiedBehind(String peerKey) {
        return new ClientNetwork(peerKey, false);
    }

    public static ClientNetwork unknown() {
        return unidentifiedBehind(UNKNOWN_PEER);
    }
}
