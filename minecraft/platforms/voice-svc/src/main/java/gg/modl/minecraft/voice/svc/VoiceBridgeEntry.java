package gg.modl.minecraft.voice.svc;

import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

public enum VoiceBridgeEntry {
    HOLDER_BRIDGE(Scope.HOLDER, SvcBridge.BRIDGE, Object.class, true),
    HOLDER_SERVICE(Scope.HOLDER, SvcBridge.SERVICE, Object.class, false),
    HOLDER_API(Scope.HOLDER, SvcBridge.API, Object.class, false),
    HOLDER_TARGET(Scope.HOLDER, SvcBridge.TARGET, Consumer.class, false),
    HOLDER_GATE(Scope.HOLDER, SvcBridge.GATE, Predicate.class, false),
    EVENT_KIND(Scope.EVENT, SvcBridge.EVENT, String.class, true),
    EVENT_PLAYER(Scope.EVENT, SvcBridge.PLAYER, UUID.class, true),
    MICROPHONE_WHISPERING(Scope.MICROPHONE, SvcBridge.WHISPERING, Boolean.class, true),
    MICROPHONE_OPUS(Scope.MICROPHONE, SvcBridge.OPUS, byte[].class, true),
    MICROPHONE_CANCEL(Scope.MICROPHONE, SvcBridge.CANCEL, Runnable.class, true);

    public static final String HEADER = "modl-voice-bridge 1";

    private final Scope scope;
    private final String key;
    private final Class<?> type;
    private final boolean required;

    VoiceBridgeEntry(Scope scope, String key, Class<?> type, boolean required) {
        this.scope = scope;
        this.key = key;
        this.type = type;
        this.required = required;
    }

    public String key() {
        return key;
    }

    public Class<?> type() {
        return type;
    }

    public String fixtureLine() {
        return scope.label + " " + key + " " + type.getName() + " " + (required ? "required" : "optional");
    }

    public static String[] eventKinds() {
        return new String[] {SvcBridge.MICROPHONE, SvcBridge.CONNECTED, SvcBridge.DISCONNECTED};
    }

    private enum Scope {
        HOLDER("holder"),
        EVENT("event"),
        MICROPHONE("microphone");

        private final String label;

        Scope(String label) {
            this.label = label;
        }
    }
}
