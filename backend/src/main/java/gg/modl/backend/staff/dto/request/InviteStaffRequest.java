package gg.modl.backend.staff.dto.request;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record InviteStaffRequest(@Nullable String email, @Nullable List<String> emails, String role) {
}
