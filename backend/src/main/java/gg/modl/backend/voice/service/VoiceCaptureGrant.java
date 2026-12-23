package gg.modl.backend.voice.service;

import gg.modl.backend.voice.data.VoiceRequesterKind;
import org.jspecify.annotations.Nullable;

public record VoiceCaptureGrant(String requestId, String serverName, String targetUuid, VoiceRequesterKind requesterKind,
                                @Nullable String requesterId) {
}
