package gg.modl.voice.recording;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class VoiceCapture {
    @Nullable CapturedVoiceClip clip;
    @Nullable Refusal refusal;

    static VoiceCapture written(CapturedVoiceClip clip) {
        return new VoiceCapture(clip, null);
    }

    static VoiceCapture refused(Refusal refusal) {
        return new VoiceCapture(null, refusal);
    }

    public enum Refusal {
        DISABLED("voice evidence is off"),
        STOPPED("the voice recorder stopped"),
        EXEMPT("the player is exempt from voice processing"),
        NOT_BUFFERED("the player has no buffered voice in the window"),
        NOT_HEARD("the reporter did not hear the player in the window"),
        MEMORY_BUDGET("the voice memory budget has no room for another capture"),
        WRITER_BUSY("too many voice clips are being written"),
        TOO_LARGE("the clip would exceed the upload limits even without context speakers"),
        UNREADABLE("none of the player's voice in the window could be read"),
        UNUPLOADABLE("the clip would not pass the upload check"),
        WRITE_FAILED("the clip file could not be written");

        private final String reason;

        Refusal(String reason) {
            this.reason = reason;
        }

        public String reason() {
            return reason;
        }
    }
}
