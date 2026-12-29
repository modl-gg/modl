package gg.modl.backend.punishment.view;

import gg.modl.backend.email.EmailAddressUtil;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.service.PunishmentQueryService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.staff.service.SuperAdminStaffSynthesizer;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class IssuerNameResolver {
    private final StaffRepository staffRepository;

    public PunishmentIssuer panelIssuer(Server server, @Nullable String sessionEmail) {
        String email = EmailAddressUtil.normalize(sessionEmail);
        if (email == null) {
            throw new ForbiddenException("No authenticated user found for this action");
        }
        return staffRepository.findByEmail(email)
            .map(staff -> PunishmentIssuer.staff(staff.getUsername(), staff.getId()))
            .orElseGet(() -> ownerWithoutStaffRecord(server, email));
    }

    private static PunishmentIssuer ownerWithoutStaffRecord(Server server, String email) {
        if (!RoleAuthorization.isSuperAdminEmail(server, email)) {
            throw new ForbiddenException("Only staff members can perform this action");
        }
        return PunishmentIssuer.staff(SuperAdminStaffSynthesizer.SUPER_ADMIN_USERNAME, null);
    }

    public String resolve(@Nullable String issuerId, @Nullable String issuerName, Server server) {
        return PunishmentMapper.resolveEntryIssuer(issuerId, issuerName, namesOf(issuerId, server));
    }

    public String label(Punishment punishment, Server server) {
        return PunishmentMapper.issuerLabel(punishment, namesOf(punishment.getIssuerId(), server));
    }

    private Map<String, String> namesOf(@Nullable String issuerId, Server server) {
        return issuerId == null ? Map.of() : batchResolve(Set.of(issuerId), server);
    }

    public Map<String, String> batchResolve(Set<String> issuerIds, Server server) {
        if (issuerIds == null || issuerIds.isEmpty()) {
            return Map.of();
        }
        return staffRepository.findUsernamesByIds(issuerIds);
    }

    public Map<String, String> resolveForPunishments(Server server, Collection<Punishment> punishments) {
        Set<String> ids = new HashSet<>();
        for (Punishment punishment : punishments) {
            ids.addAll(PunishmentQueryService.collectIssuerIds(punishment));
        }
        return batchResolve(ids, server);
    }

    public Map<String, String> resolveForPlayers(Server server, Collection<Player> players) {
        Set<String> ids = new HashSet<>();
        for (Player player : players) {
            addPunishmentIssuerIds(ids, player);
        }
        return batchResolve(ids, server);
    }

    public Map<String, String> resolveForPlayerProfiles(Server server, Collection<Player> players) {
        Set<String> ids = new HashSet<>();
        for (Player player : players) {
            addPunishmentIssuerIds(ids, player);
            addNoteIssuerIds(ids, player.getNotes());
        }
        return batchResolve(ids, server);
    }

    public List<NoteEntry> withIssuerNames(Server server, @Nullable List<NoteEntry> notes) {
        if (notes == null || notes.isEmpty()) {
            return List.of();
        }
        Set<String> ids = new HashSet<>();
        addNoteIssuerIds(ids, notes);
        return withIssuerNames(notes, batchResolve(ids, server));
    }

    public static List<NoteEntry> withIssuerNames(List<NoteEntry> notes, Map<String, String> resolvedIssuers) {
        return notes.stream().map(note -> withIssuerName(note, resolvedIssuers)).toList();
    }

    private static NoteEntry withIssuerName(NoteEntry note, Map<String, String> resolvedIssuers) {
        String issuerId = note.getIssuerId();
        if (issuerId == null) {
            return note;
        }
        return note.withIssuerName(PunishmentMapper.resolveEntryIssuer(issuerId, note.getIssuerName(), resolvedIssuers));
    }

    private static void addPunishmentIssuerIds(Set<String> ids, Player player) {
        List<Punishment> punishments = player.getPunishments();
        if (punishments == null) {
            return;
        }
        for (Punishment punishment : punishments) {
            ids.addAll(PunishmentQueryService.collectIssuerIds(punishment));
        }
    }

    private static void addNoteIssuerIds(Set<String> ids, @Nullable List<NoteEntry> notes) {
        if (notes == null) {
            return;
        }
        for (NoteEntry note : notes) {
            String issuerId = note.getIssuerId();
            if (issuerId != null) {
                ids.add(issuerId);
            }
        }
    }
}
