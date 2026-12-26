package gg.modl.backend.ticket.service;

import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.staff.service.SuperAdminStaffSynthesizer;
import gg.modl.backend.ticket.util.TicketAssigneeUtil;
import java.time.Clock;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AssigneeNames {
    private final StaffRepository staffRepository;
    private final Clock clock;

    public Optional<String> of(Server server, String staffEmail) {
        return staffRepository.findByEmail(staffEmail)
            .or(() -> Optional.ofNullable(SuperAdminStaffSynthesizer.synthesizeIfAdminEmail(server, staffEmail, clock.instant())))
            .map(Staff::getUsername)
            .map(TicketAssigneeUtil::normalizeSingle);
    }
}
