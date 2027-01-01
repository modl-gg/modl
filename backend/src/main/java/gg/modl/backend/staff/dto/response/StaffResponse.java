package gg.modl.backend.staff.dto.response;

import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;

public record StaffResponse(
    @Nullable String id,
    String email,
    @Nullable String username,
    String role,
    Kind kind,
    @Nullable String assignedMinecraftUuid,
    @Nullable String assignedMinecraftUsername,
    Instant createdAt,
    List<Action> allowedActions
) {
    public enum Kind {
        ACTIVE,
        INVITATION
    }

    public enum Action {
        CHANGE_ROLE,
        RENAME,
        REMOVE,
        ASSIGN_MINECRAFT_PLAYER,
        RESEND_INVITATION,
        CANCEL_INVITATION
    }
}
