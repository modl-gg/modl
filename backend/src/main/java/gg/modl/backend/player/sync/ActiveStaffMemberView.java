package gg.modl.backend.player.sync;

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
