package gg.modl.backend.transcription.job;

import gg.modl.backend.infrastructure.authorization.PanelPrincipalPermissions;
import gg.modl.backend.infrastructure.authorization.PlayerViewWithPermissionPolicy;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.ReportTranscriptionMode;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DeferredReportTranscription {
    private static final PlayerViewWithPermissionPolicy LISTENING = new PlayerViewWithPermissionPolicy(PermissionService.VOICE_LISTEN);

    private final TranscriptionJobs jobs;
    private final RoleAuthorization roleAuthorization;
    private final PermissionService permissionService;
    private final ScheduledDatabaseJobs scheduled;

    @Async
    public void opened(Server server, @Nullable String staffEmail, @Nullable String reporterId, List<String> clipIds,
                       ReportTranscriptionMode mode) {
        scheduled.run("report transcription on open", () -> requestOnOpen(server, staffEmail, reporterId, clipIds, mode));
    }

    void requestOnOpen(Server server, @Nullable String staffEmail, @Nullable String reporterId, List<String> clipIds,
                       ReportTranscriptionMode mode) {
        if (mode == ReportTranscriptionMode.OFF || !mayListen(server, staffEmail)) {
            return;
        }
        List<String> awaiting = jobs.awaitingTranscription(clipIds);
        if (!awaiting.isEmpty()) {
            jobs.requestAutomatic(awaiting, mode == ReportTranscriptionMode.AUTO ? TranscriptionRequester.REPORT : TranscriptionRequester.ON_OPEN,
                reporterId);
        }
    }

    private boolean mayListen(Server server, @Nullable String staffEmail) {
        RoleAuthorization.PerformerAuthority performer = roleAuthorization.panelPerformer(server, staffEmail);
        if (!performer.identified()) {
            return false;
        }
        return LISTENING.permits(
            new PanelPrincipalPermissions(server, performer.roleId(), performer.superAdmin(), permissionService));
    }
}
