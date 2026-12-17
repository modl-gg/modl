package gg.modl.backend.staff.repository;

import gg.modl.backend.staff.data.Staff;

public record AssignedMinecraftStaff(String id, String minecraftUuid, Staff staff) {
}
