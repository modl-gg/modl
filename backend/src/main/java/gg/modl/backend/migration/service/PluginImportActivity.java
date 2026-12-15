package gg.modl.backend.migration.service;

import gg.modl.backend.maintenance.MaintenanceActivity;
import gg.modl.backend.maintenance.MaintenanceKind;
import gg.modl.backend.migration.repository.ImportJobRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class PluginImportActivity implements MaintenanceActivity {
    private final ImportJobRepository jobs;
    private final Clock clock;

    @Override
    public MaintenanceKind kind() {
        return MaintenanceKind.PLUGIN_IMPORT;
    }

    @Override
    public boolean isActive() {
        Instant now = clock.instant();
        return jobs.findActive().filter(job -> !job.hasGoneStale(now)).isPresent();
    }
}
