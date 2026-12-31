package gg.modl.backend.ticket.assignment;

import org.jspecify.annotations.Nullable;

public record AssignableStaff(String name, @Nullable String minecraftUuid) {
}
