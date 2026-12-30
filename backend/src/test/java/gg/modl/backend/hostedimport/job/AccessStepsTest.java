package gg.modl.backend.hostedimport.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.failure.ConstraintViolations;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.hostedimport.HostedArchiveFixture;
import gg.modl.backend.hostedimport.ImportTestContexts;
import gg.modl.backend.hostedimport.archive.HostedArchive;
import gg.modl.backend.hostedimport.intake.ImportArchiveFiles;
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
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.StaffInsertOutcome;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.staff.service.ImportedStaffAccounts;
import gg.modl.backend.staff.service.OwnerStaffRecords;
import gg.modl.backend.staff.service.StaffLookupCache;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AccessStepsTest {
    private static final String OWNER_EMAIL = "owner@example.com";

    private static final String MINECRAFT = "0b7e8a3c-6c55-4b3a-9d8a-111111111111";
    private static final Clock CLOCK = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
    private static final RetentionPlan RETENTION = new RetentionPlan(RetentionChoice.STANDARD, 30, 365, true, 10, false, 0, 0, 0, 0);

    @TempDir
    Path directory;

    private final StaffRepository staff = mock(StaffRepository.class);
    private final TicketRepository tickets = mock(TicketRepository.class);
    private final Set<String> takenNames = new HashSet<>();
    private final List<Staff> inserted = new ArrayList<>();

    @Test
    void theSubscriptionsTotalCountsOnlyTheHoldersItRestores() throws Exception {
        HostedArchiveFixture fixture = new HostedArchiveFixture();
        for (int i = 1; i <= 5; i++) {
            fixture.line("staffs", "{\"_id\":\"s" + i + "\",\"email\":\"mod" + i + "@example.com\",\"username\":\"mod" + i + "\"}");
        }
        fixture.line("staffs", "{\"_id\":\"owner\",\"email\":\"" + OWNER_EMAIL + "\",\"username\":\"owner\"}");
        ImportPlan plan = plan(ImportTestContexts.index(fixture, directory));
        ImportChoices choices = new ImportChoices(Set.of("s1", "s3"), false, RETENTION);

        long total = subscriptions().total(plan, choices);

        assertThat(total).isEqualTo(3);
        ImportJob finished = ImportJob.started("a", ImportSource.UPLOAD, null, 1, null, Instant.EPOCH)
            .withStatus(ImportStatus.PAUSED).withReason(ImportReason.UNEXPECTED).withPhase(ImportPhase.SUBSCRIPTIONS)
            .withPhaseDone(total).withPhaseTotal(total).finishedEarly(Instant.EPOCH);
        assertThat(finished.tally().issues()).doesNotContainKey(IssueCode.SUBSCRIPTIONS_NOT_RESTORED);
    }

    @Test
    void ticketsFollowEveryRestoredMemberWhoseNameChangedAndTheMergedOwner() throws Exception {
        HostedArchiveFixture fixture = new HostedArchiveFixture()
            .line("staffs", "{\"_id\":\"s1\",\"email\":\"one@example.com\",\"username\":\"Alpha\"}")
            .line("staffs", "{\"_id\":\"s2\",\"email\":\"two@example.com\",\"username\":\"alpha_2\"}")
            .line("staffs", "{\"_id\":\"s3\",\"email\":\"three@example.com\",\"username\":\"Bravo\"}")
            .line("staffs", "{\"_id\":\"owner\",\"email\":\"" + OWNER_EMAIL + "\",\"username\":\"OldBoss\"}");
        takenNames.add("alpha");

        restoreAccess(fixture, Set.of("s1", "s2", "s3"));

        assertThat(inserted).extracting(Staff::getUsername).containsExactly("Alpha_2", "alpha_2_2", "Bravo");
        verify(tickets).renameAssignees(Map.of("alpha", "alpha_2", "alpha_2", "alpha_2_2", "oldboss", "owner"));
    }

    @Test
    void aRestoredMinecraftAccountStaysAssignedButIsNotConfirmed() throws Exception {
        restoreAccess(new HostedArchiveFixture().line("staffs", "{\"_id\":\"s1\",\"email\":\"one@example.com\",\"username\":\"Alpha\","
            + "\"assignedMinecraftUuid\":\"" + MINECRAFT + "\",\"assignedMinecraftUsername\":\"Alpha\"}"), Set.of("s1"));

        assertThat(inserted).singleElement().satisfies(staff -> {
            assertThat(staff.getAssignedMinecraftUuid()).isEqualTo(MINECRAFT);
            assertThat(staff.isMinecraftLinkConfirmed()).isFalse();
        });
    }

    @Test
    void aRestoredMemberWithoutAUsableNameGetsTheNeutralOneAndNeverOneFromTheEmail() throws Exception {
        restoreAccess(new HostedArchiveFixture().line("staffs", "{\"_id\":\"s1\",\"email\":\"private.person@example.com\"}"), Set.of("s1"));

        assertThat(inserted).singleElement().extracting(Staff::getUsername).isEqualTo("Staff");
    }

    private void restoreAccess(HostedArchiveFixture fixture, Set<String> selected) throws Exception {
        ImportPlan plan = plan(ImportTestContexts.index(fixture, directory));
        Staff owner = Staff.builder().id("owner-row").email(OWNER_EMAIL).username("Owner").build();
        when(staff.findByEmail(OWNER_EMAIL)).thenReturn(Optional.of(owner));
        when(staff.existsByUsername(anyString())).thenAnswer(call -> takenNames.contains(call.getArgument(0, String.class).toLowerCase(Locale.ROOT)));
        when(staff.insert(any())).thenAnswer(call -> {
            Staff restored = call.getArgument(0);
            inserted.add(restored);
            takenNames.add(restored.getUsername().toLowerCase(Locale.ROOT));
            return StaffInsertOutcome.INSERTED;
        });
        ImportJob job = ImportJob.started("a", ImportSource.UPLOAD, null, 1, null, Instant.EPOCH)
            .withStatus(ImportStatus.APPLYING).withPhase(ImportPhase.ACCESS);
        ImmediateUnitOfWork unitOfWork = new ImmediateUnitOfWork();
        AccessSteps steps = new AccessSteps(new ImportedStaffAccounts(staff, mock(OwnerStaffRecords.class), CLOCK), staff, tickets,
            mock(ImportTargetRepository.class), mock(PermissionService.class), mock(StaffLookupCache.class), unitOfWork, CLOCK);
        try (HostedArchive archive = HostedArchive.open(fixture.write(directory))) {
            step(steps, ImportPhase.ACCESS).run(PhaseRun.builder().job(job).server(TestServers.server("Server", OWNER_EMAIL))
                .ownerEmail(OWNER_EMAIL).archive(archive).plan(plan).choices(new ImportChoices(selected, false, RETENTION))
                .units(new RecordUnits(unitOfWork, mock(ConstraintViolations.class), mock(ImportStates.class), CLOCK))
                .files(mock(ImportArchiveFiles.class)).stopRequested(() -> false).build());
        }
    }

    private static PhaseStep step(AccessSteps steps, ImportPhase phase) {
        return steps.steps().stream().filter(step -> step.phase() == phase).findFirst().orElseThrow();
    }

    private static ImportPlan plan(ArchiveIndex index) {
        ImportContext context = ImportTestContexts.context(index);
        RoleMapper roles = new RoleMapper(context, List.of(), Set.of(), Set.of());
        return new ImportPlan(context, new SettingsImportPlan(Optional.empty(), context.types(), Map.of(), null, Set.of(), Set.of()), roles,
            StaffPlan.of(index, context.ids(), OWNER_EMAIL, roles));
    }

    private static PhaseStep subscriptions() {
        AccessSteps steps = new AccessSteps(mock(ImportedStaffAccounts.class), mock(StaffRepository.class),
            mock(TicketRepository.class), mock(ImportTargetRepository.class),
            mock(PermissionService.class), mock(StaffLookupCache.class), mock(UnitOfWork.class), CLOCK);
        return step(steps, ImportPhase.SUBSCRIPTIONS);
    }
}
