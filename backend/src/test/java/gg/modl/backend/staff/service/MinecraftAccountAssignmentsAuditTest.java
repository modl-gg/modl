package gg.modl.backend.staff.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.auth.LoginLinkRevocation;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.MinecraftAssignment;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.TestServers;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class MinecraftAccountAssignmentsAuditTest {
    private static final String ACTOR = "owner@example.com";
    private static final String MINECRAFT_UUID = "069a79f4-44e9-4726-a5be-fca90e38aaf5";

    private final Server server = TestServers.server("Server", ACTOR);
    private final StaffRepository staffRepository = mock(StaffRepository.class);
    private final PanelActionAuditor auditor = mock(PanelActionAuditor.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
    private final MinecraftAccountAssignments assignments = new MinecraftAccountAssignments(staffRepository,
        new OwnerStaffRecords(staffRepository, mock(StaffChanges.class), clock),
        mock(LoginLinkRevocation.class), mock(StaffChanges.class), auditor,
        clock);

    @Test
    void anAssignmentNamesTheStaffMemberByUsernameNeverByEmail() {
        Staff moderator = moderator(null);
        when(staffRepository.updateMinecraftAssignment(eq("staff-1"), eq(new MinecraftAssignment(MINECRAFT_UUID, "Notch", false)), any()))
            .thenReturn(true);
        when(staffRepository.findById("staff-1")).thenReturn(Optional.of(moderator(MINECRAFT_UUID)));

        assignments.store(server, moderator, new MinecraftAssignment(MINECRAFT_UUID, "Notch", false), ACTOR);

        verify(auditor).recordStaffAction(server, ACTOR, "Assigned Minecraft account " + MINECRAFT_UUID + " to mod");
        verify(auditor, never()).recordStaffAction(any(), any(), contains("@"));
    }

    @Test
    void aRemovalNamesTheStaffMemberByUsernameNeverByEmail() {
        Staff moderator = moderator(MINECRAFT_UUID);
        when(staffRepository.updateMinecraftAssignment(eq("staff-1"), eq(MinecraftAssignment.none()), any())).thenReturn(true);
        when(staffRepository.findById("staff-1")).thenReturn(Optional.of(moderator(null)));

        assignments.store(server, moderator, MinecraftAssignment.none(), ACTOR);

        verify(auditor).recordStaffAction(server, ACTOR, "Removed the Minecraft account of mod");
        verify(auditor, never()).recordStaffAction(any(), any(), contains("@"));
    }

    @Test
    void clearingAnotherMembersAccountRecordsWhoClearedIt() {
        when(staffRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator(MINECRAFT_UUID)));
        when(staffRepository.findByIdForUpdate("staff-1")).thenReturn(Optional.of(moderator(MINECRAFT_UUID)));
        when(staffRepository.updateMinecraftAssignment(eq("staff-1"), eq(MinecraftAssignment.none()), any())).thenReturn(true);
        when(staffRepository.findById("staff-1")).thenReturn(Optional.of(moderator(null)));

        assignments.clear(server, "mod@example.com", ACTOR);

        verify(auditor).recordStaffAction(server, ACTOR, "Removed the Minecraft account of mod");
    }

    private static Staff moderator(String minecraftUuid) {
        return Staff.builder()
            .id("staff-1")
            .email("mod@example.com")
            .username("mod")
            .roleId("moderator")
            .assignedMinecraftUuid(minecraftUuid)
            .build();
    }
}
