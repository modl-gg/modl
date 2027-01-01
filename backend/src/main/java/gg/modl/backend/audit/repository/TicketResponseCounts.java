package gg.modl.backend.audit.repository;

import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.data.StaffNameKey;
import java.util.Map;

public record TicketResponseCounts(Map<String, Long> byStaffId, Map<String, Long> byUnattributedName) {
    public long writtenBy(Staff staff) {
        return byStaffId.getOrDefault(staff.requireId(), 0L)
            + byUnattributedName.getOrDefault(StaffNameKey.of(staff.getUsername()), 0L);
    }
}
