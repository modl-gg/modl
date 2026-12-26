package gg.modl.backend.staff.dto.request;

import org.jspecify.annotations.Nullable;

public record AssignMinecraftPlayerRequest(@Nullable String minecraftUuid, @Nullable String minecraftUsername) {
}
