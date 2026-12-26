package gg.modl.backend.role.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.role.data.StaffRole;
import gg.modl.backend.role.repository.StaffRoleRepository;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.staff.repository.StaffRepository;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

public final class StoredRoles {
    private StoredRoles() {
    }

    public static PermissionService permissionsWith(StaffRepository staff, StaffRole... stored) {
        List<StaffRole> roles = Stream.of(stored).sorted(Comparator.comparingInt(StaffRole::getOrder)).toList();
        StaffRoleRepository repository = mock(StaffRoleRepository.class);
        when(repository.findAllOrdered()).thenReturn(roles);
        when(repository.findById(anyString())).thenAnswer(call ->
            roles.stream().filter(role -> role.getId().equals(call.getArgument(0))).findFirst());
        when(repository.findByIds(any())).thenAnswer(call -> {
            Collection<String> ids = call.getArgument(0);
            return roles.stream().filter(role -> ids.contains(role.getId())).toList();
        });
        when(repository.findByNameIgnoreCase(anyString())).thenAnswer(call ->
            roles.stream().filter(role -> role.getName().equalsIgnoreCase(call.getArgument(0))).findFirst());
        return new PermissionService(repository, mock(PunishmentTypeService.class), staff);
    }
}
