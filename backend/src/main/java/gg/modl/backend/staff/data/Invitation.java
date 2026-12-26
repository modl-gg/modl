package gg.modl.backend.staff.data;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Invitation {
    private String id;

    private String email;

    private String roleId;

    private @Nullable String invitedById;

    private String tokenHash;

    private Instant expiresAt;

    private Instant createdAt;

    private Instant updatedAt;
}
