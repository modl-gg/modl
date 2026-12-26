package gg.modl.backend.staff.service;

import gg.modl.backend.role.data.StaffRole;
import gg.modl.backend.staff.dto.response.StaffResponse;
import java.util.List;

public record StaffDirectory(List<StaffResponse> staff, List<StaffRole> grantableRoles) {
}
