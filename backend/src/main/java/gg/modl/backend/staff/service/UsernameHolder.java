package gg.modl.backend.staff.service;

import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;

enum UsernameHolder {
    OWNER,
    STAFF;

    static UsernameHolder of(Server server, String email) {
        return RoleAuthorization.isSuperAdminEmail(server, email) ? OWNER : STAFF;
    }
}
