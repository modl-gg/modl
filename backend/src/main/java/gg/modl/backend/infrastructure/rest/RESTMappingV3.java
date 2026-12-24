package gg.modl.backend.infrastructure.rest;

public final class RESTMappingV3 {
    public static final String PREFIX = "/v3";
    public static final String PREFIX_MINECRAFT = PREFIX + "/minecraft";
    public static final String MINECRAFT_VOICE_CLIPS = PREFIX_MINECRAFT + "/voice-clips";
    public static final String MINECRAFT_VOICE_SEGMENTS = PREFIX_MINECRAFT + "/voice/segments";
    public static final String MINECRAFT_VOICE_ACTIVITY = PREFIX_MINECRAFT + "/voice/activity";
    public static final String MINECRAFT_TICKETS = PREFIX_MINECRAFT + "/tickets";

    private RESTMappingV3() {
    }
}
