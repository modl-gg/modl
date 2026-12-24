package gg.modl.backend.infrastructure.authorization;

public record PlayerViewWithPermissionPolicy(String permission) implements PanelAccessPolicy {

    @Override
    public boolean permitsWithoutRole(PanelAccessRequest request) {
        return false;
    }

    @Override
    public boolean permitsWithRole(PanelAccessRequest request, PanelPrincipalPermissions permissions) {
        return permits(permissions);
    }

    public boolean permits(PanelPrincipalPermissions permissions) {
        return permissions.canViewPlayers() && permissions.has(permission);
    }
}
