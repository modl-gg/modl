package gg.modl.backend.player.dto.response;

import java.util.List;

public record ActiveStaffMemberView(
    String minecraftUuid,
    String minecraftUsername,
    String staffUsername,
    String staffId,
    String staffRole,
    boolean superAdmin,
    List<String> permissions,
    boolean twoFactorSessionValid
) {
}
