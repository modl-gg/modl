package gg.modl.minecraft.core.staff;

import revxrsal.commands.command.CommandActor;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.util.CommandUtil;
import gg.modl.minecraft.core.util.Permissions;

import java.util.UUID;

public final class PermissionUtil {
    private PermissionUtil() {}

    public static boolean isStaff(CommandActor actor, Cache cache) {
        if (CommandUtil.isConsole(actor)) return false;
        return isStaff(actor.uniqueId(), cache);
    }

    public static boolean isStaff(UUID playerUuid, Cache cache) {
        return cache.isStaffMemberByPermissions(playerUuid);
    }

    public static boolean canViewPlayers(UUID playerUuid, Cache cache) {
        return cache.hasPermission(playerUuid, Permissions.PUNISHMENT_VIEW)
                || cache.hasPermission(playerUuid, Permissions.PUNISHMENT_MODIFY)
                || cache.hasAnyPermissionWithPrefix(playerUuid, Permissions.PUNISHMENT_APPLY_PREFIX);
    }

    public static String punishmentApplyPermission(int typeOrdinal) {
        return Permissions.PUNISHMENT_APPLY_PREFIX + typeOrdinal;
    }
}

