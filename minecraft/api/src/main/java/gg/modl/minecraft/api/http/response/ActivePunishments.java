package gg.modl.minecraft.api.http.response;

import gg.modl.minecraft.api.SimplePunishment;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

@Value
public class ActivePunishments {
    private static final ActivePunishments NONE = new ActivePunishments(Collections.<SimplePunishment>emptyList());

    List<SimplePunishment> punishments;

    public static ActivePunishments none() {
        return NONE;
    }

    public @Nullable SimplePunishment ban() {
        return first(SimplePunishment::isBan);
    }

    public @Nullable SimplePunishment chatMute() {
        return first(SimplePunishment::mutesChat);
    }

    public @Nullable SimplePunishment voiceMute() {
        return first(SimplePunishment::mutesVoice);
    }

    private @Nullable SimplePunishment first(Predicate<SimplePunishment> kind) {
        for (SimplePunishment punishment : punishments) {
            if (kind.test(punishment)) return punishment;
        }
        return null;
    }
}
