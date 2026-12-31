package gg.modl.backend.appeal.data;

import gg.modl.backend.infrastructure.web.ClientNetwork;
import org.jspecify.annotations.Nullable;

public record TypedAppealCode(@Nullable String code, ClientNetwork clientNetwork) {
    @Override
    public String toString() {
        return "TypedAppealCode[typed=" + (code != null) + "]";
    }
}
