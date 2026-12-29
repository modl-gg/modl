package gg.modl.backend.settings.controller;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.VoiceScope;

public final class VoiceScopeProtos {
    private VoiceScopeProtos() {
    }

    public static gg.modl.proto.modl.v1.VoiceScope offeredBy(PunishmentType type) {
        return type.producesMutes() ? toProto(type.voiceScope()) : gg.modl.proto.modl.v1.VoiceScope.VOICE_SCOPE_UNSPECIFIED;
    }

    public static gg.modl.proto.modl.v1.VoiceScope toProto(VoiceScope scope) {
        return switch (scope) {
            case CHAT -> gg.modl.proto.modl.v1.VoiceScope.VOICE_SCOPE_CHAT;
            case CHAT_AND_VOICE -> gg.modl.proto.modl.v1.VoiceScope.VOICE_SCOPE_CHAT_AND_VOICE;
            case VOICE -> gg.modl.proto.modl.v1.VoiceScope.VOICE_SCOPE_VOICE;
        };
    }

    public static VoiceScope fromProto(gg.modl.proto.modl.v1.VoiceScope scope) {
        return switch (scope) {
            case VOICE_SCOPE_CHAT -> VoiceScope.CHAT;
            case VOICE_SCOPE_CHAT_AND_VOICE -> VoiceScope.CHAT_AND_VOICE;
            case VOICE_SCOPE_VOICE -> VoiceScope.VOICE;
            case VOICE_SCOPE_UNSPECIFIED, UNRECOGNIZED -> throw new ValidationException("Unknown voice scope");
        };
    }
}
