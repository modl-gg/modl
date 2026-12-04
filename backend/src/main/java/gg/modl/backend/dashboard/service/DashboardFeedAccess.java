package gg.modl.backend.dashboard.service;

import gg.modl.backend.infrastructure.authorization.PanelPrincipalPermissions;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DashboardFeedAccess {
    private static final String NO_FEED_ACCESS = "Insufficient permissions";

    private final RoleAuthorization roleAuthorization;
    private final PermissionService permissionService;

    public void requireTicketFeed(Server server, @Nullable String staffEmail) {
        require(server, staffEmail, permissions -> permissions.has(PermissionService.TICKET_VIEW_ALL));
    }

    public void requirePunishmentFeed(Server server, @Nullable String staffEmail) {
        require(server, staffEmail, PanelPrincipalPermissions::canViewPlayers);
    }

    private void require(Server server, @Nullable String staffEmail, Predicate<PanelPrincipalPermissions> rule) {
        RoleAuthorization.PerformerAuthority performer = roleAuthorization.panelPerformer(server, staffEmail);
        if (!performer.identified()
            || !rule.test(new PanelPrincipalPermissions(server, performer.roleId(), performer.superAdmin(), permissionService))) {
            throw new ForbiddenException(NO_FEED_ACCESS);
        }
    }
}
