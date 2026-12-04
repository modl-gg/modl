package gg.modl.backend.player.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.TestServers;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class IssuerNameResolverNotesTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final StaffRepository staffRepository = mock(StaffRepository.class);
    private final IssuerNameResolver resolver = new IssuerNameResolver(staffRepository);
    private final Server server = TestServers.server("server", "admin@example.com");

    @Test
    void aStaffNoteIsNamedByTheIssuersCurrentUsername() {
        NoteEntry warning = note("warning", null, "staff-1");
        when(staffRepository.findUsernamesByIds(Set.of("staff-1"))).thenReturn(Map.of("staff-1", "Admin"));

        List<NoteEntry> named = resolver.withIssuerNames(server, List.of(warning));

        assertEquals("Admin", named.getFirst().getIssuerName());
        assertEquals("staff-1", named.getFirst().getIssuerId());
        assertNull(warning.getIssuerName());
    }

    @Test
    void notesWithoutAStaffIdKeepTheirStoredNameWithoutALookup() {
        NoteEntry console = note("console", "Console", null);

        List<NoteEntry> named = resolver.withIssuerNames(server, List.of(console));

        assertSame(console, named.getFirst());
        verifyNoInteractions(staffRepository);
    }

    @Test
    void profilesResolveNoteAndPunishmentIssuersInOneLookup() {
        Punishment punishment = new Punishment();
        punishment.setId("ban");
        punishment.setIssuerId("staff-2");
        Player player = Player.builder()
            .id("player-id")
            .minecraftUuid(UUID.randomUUID())
            .notes(List.of(note("warning", null, "staff-1")))
            .punishments(List.of(punishment))
            .build();
        Map<String, String> names = Map.of("staff-1", "Admin", "staff-2", "Moderator");
        when(staffRepository.findUsernamesByIds(Set.of("staff-1", "staff-2"))).thenReturn(names);

        Map<String, String> resolved = resolver.resolveForPlayerProfiles(server, List.of(player));

        assertEquals(names, resolved);
        assertEquals("Admin",
            IssuerNameResolver.withIssuerNames(player.getNotes(), resolved).getFirst().getIssuerName());
    }

    private static NoteEntry note(String id, String issuerName, String issuerId) {
        return NoteEntry.builder()
            .id(id)
            .text(id)
            .date(NOW)
            .issuerName(issuerName)
            .issuerId(issuerId)
            .kind(PlayerNoteKind.WARNING)
            .build();
    }
}
