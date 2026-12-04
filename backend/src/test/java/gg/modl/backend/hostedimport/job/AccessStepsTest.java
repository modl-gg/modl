package gg.modl.backend.hostedimport.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.hostedimport.HostedArchiveFixture;
import gg.modl.backend.hostedimport.ImportTestContexts;
import gg.modl.backend.hostedimport.mapping.ArchiveIndex;
import gg.modl.backend.hostedimport.mapping.ImportContext;
import gg.modl.backend.hostedimport.mapping.RoleMapper;
import gg.modl.backend.hostedimport.mapping.SettingsImport.SettingsImportPlan;
import gg.modl.backend.hostedimport.mapping.StaffPlan;
import gg.modl.backend.hostedimport.model.ImportChoices;
import gg.modl.backend.hostedimport.model.ImportJob;
import gg.modl.backend.hostedimport.model.ImportPhase;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.hostedimport.model.ImportSource;
import gg.modl.backend.hostedimport.model.ImportStatus;
import gg.modl.backend.hostedimport.model.IssueCode;
import gg.modl.backend.hostedimport.model.RetentionChoice;
import gg.modl.backend.hostedimport.model.RetentionPlan;
import gg.modl.backend.hostedimport.repository.ImportTargetRepository;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.staff.service.ImportedStaffAccounts;
import gg.modl.backend.staff.service.StaffLookupCache;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AccessStepsTest {
    private static final String OWNER_EMAIL = "owner@example.com";

    @TempDir
    Path directory;

    @Test
    void theSubscriptionsTotalCountsOnlyTheHoldersItRestores() throws Exception {
        HostedArchiveFixture fixture = new HostedArchiveFixture();
        for (int i = 1; i <= 5; i++) {
            fixture.line("staffs", "{\"_id\":\"s" + i + "\",\"email\":\"mod" + i + "@example.com\",\"username\":\"mod" + i + "\"}");
        }
        fixture.line("staffs", "{\"_id\":\"owner\",\"email\":\"" + OWNER_EMAIL + "\",\"username\":\"owner\"}");
        ImportPlan plan = plan(ImportTestContexts.index(fixture, directory));
        ImportChoices choices = new ImportChoices(Set.of("s1", "s3"), false,
            new RetentionPlan(RetentionChoice.STANDARD, 30, 365, true, 10, false, 0, 0, 0, 0));

        long total = subscriptions().total(plan, choices);

        assertThat(total).isEqualTo(3);
        ImportJob finished = ImportJob.started("a", ImportSource.UPLOAD, null, 1, null, Instant.EPOCH)
            .withStatus(ImportStatus.PAUSED).withReason(ImportReason.UNEXPECTED).withPhase(ImportPhase.SUBSCRIPTIONS)
            .withPhaseDone(total).withPhaseTotal(total).finishedEarly(Instant.EPOCH);
        assertThat(finished.tally().issues()).doesNotContainKey(IssueCode.SUBSCRIPTIONS_NOT_RESTORED);
    }

    private static ImportPlan plan(ArchiveIndex index) {
        ImportContext context = ImportTestContexts.context(index);
        RoleMapper roles = new RoleMapper(context, List.of(), Set.of());
        return new ImportPlan(context, new SettingsImportPlan(Optional.empty(), context.types(), Map.of(), null, Set.of(), Set.of()), roles,
            StaffPlan.of(index, context.ids(), OWNER_EMAIL, roles));
    }

    private static PhaseStep subscriptions() {
        AccessSteps steps = new AccessSteps(mock(ImportedStaffAccounts.class), mock(StaffRepository.class), mock(ImportTargetRepository.class),
            mock(PermissionService.class), mock(StaffLookupCache.class), mock(UnitOfWork.class), Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
        return steps.steps().stream().filter(step -> step.phase() == ImportPhase.SUBSCRIPTIONS).findFirst().orElseThrow();
    }
}
