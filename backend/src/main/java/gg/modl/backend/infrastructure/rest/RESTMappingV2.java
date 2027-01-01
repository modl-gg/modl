package gg.modl.backend.infrastructure.rest;

public final class RESTMappingV2 {
    public static final String PREFIX = "/v2";
    public static final String PREFIX_MINECRAFT = PREFIX + "/minecraft";
    private static final String PLAYERS = "/players";
    public static final String MINECRAFT_PLAYERS = PREFIX_MINECRAFT + PLAYERS;
    public static final String MINECRAFT_SYNC = MINECRAFT_PLAYERS + "/sync";
    public static final String MINECRAFT_COMPATIBILITY = PREFIX_MINECRAFT + "/compatibility";
    public static final String MINECRAFT_STARTUP = PREFIX_MINECRAFT + "/startup";

    private RESTMappingV2() {
    }
}
