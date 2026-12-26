package gg.modl.minecraft.api.http.request;

import gg.modl.minecraft.api.PlayerNoteKind;
import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
public class CreatePlayerNoteRequest {
    String targetUuid;
    @Nullable String issuerName;
    ActionIssuer issuer;
    PlayerNoteKind kind;
    String text;
}
