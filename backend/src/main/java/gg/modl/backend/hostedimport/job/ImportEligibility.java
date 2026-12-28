package gg.modl.backend.hostedimport.job;

import gg.modl.backend.hostedimport.model.ImportBlocker;
import gg.modl.backend.hostedimport.model.ImportJob;
import gg.modl.backend.hostedimport.repository.ImportTargetRepository;
import gg.modl.backend.maintenance.MaintenanceKind;
import gg.modl.backend.maintenance.MaintenanceOperations;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.server.data.SetupProgress;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ImportEligibility {
    private final ImportTargetRepository targets;
    private final MaintenanceOperations maintenance;
    private final Clock clock;

    public List<ImportBlocker> blockers(Server server, Optional<ImportJob> current) {
        List<ImportBlocker> blockers = new ArrayList<>();
        SetupProgress setup = server.getSetup();
        if (setup == null || setup.isCompleted()) {
            blockers.add(ImportBlocker.SETUP_COMPLETED);
        }
        if (current.filter(job -> job.status().isFinal()).isPresent()) {
            blockers.add(ImportBlocker.ALREADY_IMPORTED);
        }
        blockers.addAll(dataBlockers(server));
        return List.copyOf(blockers);
    }

    public List<ImportBlocker> dataBlockers(Server server) {
        List<ImportBlocker> blockers = new ArrayList<>();
        if (targets.hasPunishments()) {
            blockers.add(ImportBlocker.HAS_PUNISHMENTS);
        }
        if (targets.hasStaffOtherThan(Objects.requireNonNullElse(server.getAdminEmail(), ""))
            || targets.hasActiveInvitations(clock.instant())) {
            blockers.add(ImportBlocker.HAS_STAFF);
        }
        if (targets.hasArticlesBesidesStarters()) {
            blockers.add(ImportBlocker.HAS_ARTICLES);
        }
        maintenance.conflicts(MaintenanceKind.HOSTED_IMPORT).stream().map(ImportBlocker::of).distinct().forEach(blockers::add);
        return blockers;
    }
}
