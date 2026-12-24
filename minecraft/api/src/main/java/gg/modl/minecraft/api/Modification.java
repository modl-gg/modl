package gg.modl.minecraft.api;

import com.google.gson.annotations.SerializedName;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.function.Predicate;

@NoArgsConstructor @AllArgsConstructor @Getter
public final class Modification {
    private @Nullable @SerializedName("type") Type type;
    private @Nullable @SerializedName("issuerName") String issuer;
    private @Nullable @SerializedName("date") Instant issued;
    private @Nullable @SerializedName("effectiveDuration") Long effectiveDuration;
    private @Nullable @SerializedName("reason") String reason;
    private @Nullable @SerializedName("issuerId") String issuerId;
    private @Nullable @SerializedName("appealTicketId") String appealTicketId;

    public Modification(@Nullable Type type, @Nullable String issuer, @Nullable Instant issued,
                        @Nullable Long effectiveDuration) {
        this(type, issuer, issued, effectiveDuration, null, null, null);
    }

    public static @Nullable Modification lastOf(List<Modification> modifications, Predicate<Type> matcher) {
        Modification last = null;
        for (Modification modification : modifications) {
            Type modificationType = modification.getType();
            if (modificationType != null && matcher.test(modificationType)) last = modification;
        }
        return last;
    }

    public static @Nullable Long effectiveDuration(List<Modification> modifications, @Nullable Long recordedDuration) {
        Modification change = lastOf(modifications, Type::isDurationChange);
        Long duration = change != null ? change.getEffectiveDuration() : recordedDuration;
        return duration != null && duration > 0 ? duration : null;
    }

    public enum Type {
        MANUAL_PARDON,
        APPEAL_ACCEPT,
        APPEAL_REJECT,
        APPEAL_DURATION_CHANGE,
        SYSTEM_PARDON,
        MANUAL_DURATION_CHANGE,
        ROLLBACK,
        SET_ALT_BLOCKING_TRUE,
        SET_ALT_BLOCKING_FALSE,
        SET_WIPING_TRUE,
        SET_WIPING_FALSE,
        AUTOMATED_CONFIRMED,
        SET_VOICE_MUTE_TRUE,
        SET_VOICE_MUTE_FALSE;

        public boolean isPardon() {
            return this == MANUAL_PARDON || this == APPEAL_ACCEPT || this == SYSTEM_PARDON;
        }

        public boolean isDurationChange() {
            return this == MANUAL_DURATION_CHANGE || this == APPEAL_DURATION_CHANGE;
        }

        public boolean endsEnforcement() {
            return isPardon() || this == ROLLBACK;
        }

        public static @Nullable Type fromName(@Nullable String name) {
            for (Type type : values()) {
                if (type.name().equals(name)) return type;
            }
            return null;
        }
    }
}
