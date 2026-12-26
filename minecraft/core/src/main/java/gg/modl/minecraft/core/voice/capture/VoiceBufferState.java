package gg.modl.minecraft.core.voice.capture;

import gg.modl.proto.modl.v1.VoiceBufferStatus;

public enum VoiceBufferState {
    OFF(VoiceBufferStatus.VOICE_BUFFER_STATUS_OFF, 0),
    NOT_BUFFERED(VoiceBufferStatus.VOICE_BUFFER_STATUS_NOT_BUFFERED, 1),
    UNKNOWN(VoiceBufferStatus.VOICE_BUFFER_STATUS_UNSPECIFIED, 2),
    EXEMPT(VoiceBufferStatus.VOICE_BUFFER_STATUS_EXEMPT, 3),
    BUFFERED(VoiceBufferStatus.VOICE_BUFFER_STATUS_BUFFERED, 4);

    private final VoiceBufferStatus status;
    private final int weight;

    VoiceBufferState(VoiceBufferStatus status, int weight) {
        this.status = status;
        this.weight = weight;
    }

    public VoiceBufferStatus toProto() {
        return status;
    }

    public static VoiceBufferState of(VoiceBufferStatus status) {
        for (VoiceBufferState state : values()) {
            if (state.status == status) return state;
        }
        return UNKNOWN;
    }

    public VoiceBufferState strongest(VoiceBufferState other) {
        return other.weight > weight ? other : this;
    }
}
