package gg.modl.backend.livemoderation.settings;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.proto.modl.v1.LiveChatMode;
import gg.modl.proto.modl.v1.LiveVoiceMode;
import gg.modl.proto.modl.v1.LiveVoiceScope;

public final class LiveModerationProtos {
    private LiveModerationProtos() {
    }

    public static LiveChatMode toProto(gg.modl.backend.livemoderation.settings.LiveChatMode mode) {
        return switch (mode) {
            case OFF -> LiveChatMode.LIVE_CHAT_MODE_OFF;
            case MEASURE -> LiveChatMode.LIVE_CHAT_MODE_MEASURE;
            case OBSERVE -> LiveChatMode.LIVE_CHAT_MODE_OBSERVE;
            case ACT -> LiveChatMode.LIVE_CHAT_MODE_ACT;
        };
    }

    public static gg.modl.backend.livemoderation.settings.LiveChatMode fromProto(LiveChatMode mode) {
        return switch (mode) {
            case LIVE_CHAT_MODE_OFF -> gg.modl.backend.livemoderation.settings.LiveChatMode.OFF;
            case LIVE_CHAT_MODE_MEASURE -> gg.modl.backend.livemoderation.settings.LiveChatMode.MEASURE;
            case LIVE_CHAT_MODE_OBSERVE -> gg.modl.backend.livemoderation.settings.LiveChatMode.OBSERVE;
            case LIVE_CHAT_MODE_ACT -> gg.modl.backend.livemoderation.settings.LiveChatMode.ACT;
            case LIVE_CHAT_MODE_UNSPECIFIED, UNRECOGNIZED -> throw new ValidationException("Choose a live chat mode");
        };
    }

    public static LiveVoiceMode toProto(gg.modl.backend.livemoderation.settings.LiveVoiceMode mode) {
        return switch (mode) {
            case OFF -> LiveVoiceMode.LIVE_VOICE_MODE_OFF;
            case MEASURE -> LiveVoiceMode.LIVE_VOICE_MODE_MEASURE;
            case OBSERVE -> LiveVoiceMode.LIVE_VOICE_MODE_OBSERVE;
        };
    }

    public static gg.modl.backend.livemoderation.settings.LiveVoiceMode fromProto(LiveVoiceMode mode) {
        return switch (mode) {
            case LIVE_VOICE_MODE_OFF -> gg.modl.backend.livemoderation.settings.LiveVoiceMode.OFF;
            case LIVE_VOICE_MODE_MEASURE -> gg.modl.backend.livemoderation.settings.LiveVoiceMode.MEASURE;
            case LIVE_VOICE_MODE_OBSERVE -> gg.modl.backend.livemoderation.settings.LiveVoiceMode.OBSERVE;
            case LIVE_VOICE_MODE_UNSPECIFIED, UNRECOGNIZED -> throw new ValidationException("Choose a live voice mode");
        };
    }

    public static LiveVoiceScope toProto(gg.modl.backend.livemoderation.settings.LiveVoiceScope scope) {
        return switch (scope) {
            case WATCHED -> LiveVoiceScope.LIVE_VOICE_SCOPE_WATCHED;
            case EVERYONE -> LiveVoiceScope.LIVE_VOICE_SCOPE_EVERYONE;
        };
    }

    public static gg.modl.backend.livemoderation.settings.LiveVoiceScope fromProto(LiveVoiceScope scope) {
        return switch (scope) {
            case LIVE_VOICE_SCOPE_WATCHED -> gg.modl.backend.livemoderation.settings.LiveVoiceScope.WATCHED;
            case LIVE_VOICE_SCOPE_EVERYONE -> gg.modl.backend.livemoderation.settings.LiveVoiceScope.EVERYONE;
            case LIVE_VOICE_SCOPE_UNSPECIFIED, UNRECOGNIZED -> throw new ValidationException("Choose a live voice scope");
        };
    }
}
