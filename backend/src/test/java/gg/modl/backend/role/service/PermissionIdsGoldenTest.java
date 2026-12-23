package gg.modl.backend.role.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import gg.modl.backend.role.data.Permission;
import gg.modl.backend.role.repository.StaffRoleRepository;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.proto.fixtures.PermissionIds;
import org.junit.jupiter.api.Test;

class PermissionIdsGoldenTest {
    @Test
    void theSharedFixtureListsExactlyTheCatalogPermissionsThePluginChecks() {
        PermissionService catalog = new PermissionService(mock(StaffRoleRepository.class), mock(PunishmentTypeService.class),
            mock(StaffRepository.class));

        assertThat(catalog.getBasePermissions()).extracting(Permission::id).containsExactlyElementsOf(PermissionIds.catalog());
    }
}
