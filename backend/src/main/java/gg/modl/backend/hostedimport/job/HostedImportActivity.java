package gg.modl.backend.hostedimport.job;

import gg.modl.backend.maintenance.MaintenanceActivity;
import gg.modl.backend.maintenance.MaintenanceKind;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class HostedImportActivity implements MaintenanceActivity {
    private final ImportStates states;

    @Override
    public MaintenanceKind kind() {
        return MaintenanceKind.HOSTED_IMPORT;
    }

    @Override
    public boolean isActive() {
        return states.current().filter(job -> job.status().isInProgress()).isPresent();
    }
}
