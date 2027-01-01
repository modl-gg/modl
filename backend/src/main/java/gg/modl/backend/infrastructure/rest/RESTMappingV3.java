package gg.modl.backend.infrastructure.rest;

import java.util.List;

public final class RESTMappingV3 {
    public static final String PREFIX = "/v3";
    public static final String PREFIX_MINECRAFT = PREFIX + "/minecraft";
    public static final String MINECRAFT_VOICE_CLIPS = PREFIX_MINECRAFT + "/voice-clips";
    public static final String MINECRAFT_VOICE_SEGMENTS = PREFIX_MINECRAFT + "/voice/segments";
    public static final String MINECRAFT_VOICE_ACTIVITY = PREFIX_MINECRAFT + "/voice/activity";
    public static final String MINECRAFT_TICKETS = PREFIX_MINECRAFT + "/tickets";
    private static final String MINECRAFT_PLAYERS = PREFIX_MINECRAFT + "/players";
    public static final String MINECRAFT_LOGIN_CHECK = MINECRAFT_PLAYERS + "/login-check";
    public static final String MINECRAFT_JOIN = MINECRAFT_PLAYERS + "/join";
    public static final String MINECRAFT_SYNC = MINECRAFT_PLAYERS + "/sync";
    public static final List<String> MINECRAFT_LOGIN_ROUTES = List.of(MINECRAFT_LOGIN_CHECK, MINECRAFT_JOIN);

    private RESTMappingV3() {
    }
}
