package gg.modl.backend.hostedimport.job;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.hostedimport.archive.ArchiveDocument;
import gg.modl.backend.hostedimport.mapping.StaffPlan;
import gg.modl.backend.hostedimport.mapping.StaffPlan.Candidate;
import gg.modl.backend.hostedimport.mapping.StaffRecords;
import gg.modl.backend.hostedimport.model.ImportChoices;
import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportPhase;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.hostedimport.model.ImportSubject;
import gg.modl.backend.hostedimport.model.IssueCode;
import gg.modl.backend.hostedimport.repository.ImportTargetRepository;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.data.StaffNameKey;
import gg.modl.backend.staff.repository.StaffInsertOutcome;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.staff.service.ImportedStaffAccounts;
import gg.modl.backend.staff.service.StaffLookupCache;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AccessSteps {
    private static final long RESTORED = 1;

    private final ImportedStaffAccounts accounts;
    private final StaffRepository staffRepository;
    private final TicketRepository tickets;
    private final ImportTargetRepository targets;
    private final PermissionService permissionService;
    private final StaffLookupCache staffLookupCache;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    List<PhaseStep> steps() {
        return List.of(new Access(), new Subscriptions());
    }

    private final class Access implements PhaseStep {
        @Override
        public ImportPhase phase() {
            return ImportPhase.ACCESS;
        }

        @Override
        public long total(ImportPlan plan, ImportChoices choices) {
            return RESTORED;
        }

        @Override
        public void run(PhaseRun run) {
            if (run.cursor() >= RESTORED) {
                return;
            }
            StaffPlan plan = run.plan().staff();
            Set<String> selected = run.choices().staffIds();
            long unselected = plan.candidates().stream()
                .filter(candidate -> !selected.contains(candidate.sourceId()))
                .filter(candidate -> plan.ownerDocument(run.choices().mergeArchivedOwner())
                    .map(Candidate::sourceId).filter(candidate.sourceId()::equals).isEmpty())
                .count();
            run.issues().report(IssueCode.STAFF_NOT_RESTORED, unselected);
            run.commitState(RESTORED, () -> {
                Staff owner = accounts.ownerRecord(run.server()).orElseThrow(() -> new ImportFailure(ImportReason.UNEXPECTED));
                Set<String> claimedMinecraft = new HashSet<>();
                if (owner.getAssignedMinecraftUuid() != null) {
                    claimedMinecraft.add(owner.getAssignedMinecraftUuid());
                }
                Map<String, String> storedNames = new HashMap<>();
                plan.ownerDocument(run.choices().mergeArchivedOwner()).ifPresent(document -> {
                    ownerPreferences(owner, document, run);
                    rename(document, owner, storedNames);
                });
                plan.candidates().stream()
                    .filter(candidate -> selected.contains(candidate.sourceId()))
                    .forEach(candidate -> restore(candidate, claimedMinecraft, run)
                        .ifPresent(staff -> rename(candidate, staff, storedNames)));
                tickets.renameAssignees(storedNames);
                unitOfWork.afterCommit(() -> {
                    permissionService.evictPermissionCache();
                    staffLookupCache.evictAll();
                });
            });
        }

        private void ownerPreferences(Staff owner, Candidate document, PhaseRun run) {
            Staff archived = StaffRecords.toStaff(document, run.context().fit(), run.context().exportTime());
            String ownerId = owner.getId();
            if (ownerId == null) {
                throw new IllegalStateException("The stored owner record has no id");
            }
            staffRepository.updateProfile(ownerId, null, archived.getLanguage(), archived.getDateFormat(), clock.instant());
        }

        private static void rename(Candidate archived, Staff stored, Map<String, String> storedNames) {
            String archivedName = StaffNameKey.of(archived.username().trim());
            String storedName = StaffNameKey.of(stored.getUsername());
            if (!archivedName.isEmpty() && !archivedName.equals(storedName)) {
                storedNames.put(archivedName, storedName);
            }
        }

        private Optional<Staff> restore(Candidate candidate, Set<String> claimedMinecraft, PhaseRun run) {
            Staff staff = StaffRecords.toStaff(candidate, run.context().fit(), run.context().exportTime());
            String minecraft = candidate.minecraftUuid();
            if (minecraft != null) {
                boolean free = claimedMinecraft.add(minecraft) && staffRepository.findByAssignedMinecraftUuid(minecraft).isEmpty();
                if (free) {
                    staff.setAssignedMinecraftUuid(minecraft);
                    staff.setAssignedMinecraftUsername(run.context().fit().cutIfPresent(candidate.minecraftUsername(), 100));
                } else {
                    run.issues().report(IssueCode.STAFF_LINK_DROPPED, candidate.email());
                }
            }
            String requested = staff.getUsername();
            StaffInsertOutcome outcome = accounts.insertRestored(staff);
            if (outcome != StaffInsertOutcome.INSERTED) {
                run.issues().report(IssueCode.STAFF_NOT_RESTORED, candidate.email());
                return Optional.empty();
            }
            if (!Objects.equals(requested, staff.getUsername())) {
                run.issues().report(IssueCode.STAFF_RENAMED, candidate.email());
            }
            run.issues().imported(ImportSubject.STAFF);
            return Optional.of(staff);
        }
    }

    private final class Subscriptions implements PhaseStep {
        @Override
        public ImportPhase phase() {
            return ImportPhase.SUBSCRIPTIONS;
        }

        @Override
        public long total(ImportPlan plan, ImportChoices choices) {
            return holders(plan.staff(), choices).size();
        }

        @Override
        public void run(PhaseRun run) {
            List<Holder> holders = holders(run.plan().staff(), run.choices());
            for (int index = (int) run.cursor(); index < holders.size(); index++) {
                Holder holder = holders.get(index);
                String email = holder.email(run.ownerEmail());
                List<Subscription> subscriptions = subscriptions(holder.document().source(), run);
                run.commitState(index + 1L, () -> subscriptions.forEach(subscription -> {
                    staffRepository.subscribe(email, subscription.ticketId(), subscription.subscribedAt());
                    if (subscription.lastReadAt() != null) {
                        staffRepository.markSubscriptionRead(email, subscription.ticketId(), subscription.lastReadAt());
                    }
                }));
            }
        }

        private static List<Holder> holders(StaffPlan plan, ImportChoices choices) {
            List<Holder> holders = new ArrayList<>();
            plan.ownerDocument(choices.mergeArchivedOwner()).ifPresent(document -> holders.add(new Holder(document, true)));
            plan.candidates().stream()
                .filter(candidate -> choices.staffIds().contains(candidate.sourceId()))
                .forEach(candidate -> holders.add(new Holder(candidate, false)));
            return holders;
        }

        private List<Subscription> subscriptions(ArchiveDocument staff, PhaseRun run) {
            List<Subscription> wanted = new ArrayList<>();
            for (ArchiveDocument subscription : staff.documents("subscribedTickets")) {
                String ticketId = run.context().ticketIds().of(StaffRecords.subscribedTicket(subscription));
                if (ticketId != null && StaffRecords.isActiveSubscription(subscription)) {
                    wanted.add(new Subscription(ticketId,
                        Objects.requireNonNullElse(subscription.instant("subscribedAt"), run.context().exportTime()),
                        subscription.instant("lastReadAt")));
                }
            }
            Set<String> existing = targets.existingTicketIds(wanted.stream().map(Subscription::ticketId).toList());
            long dangling = wanted.stream().filter(subscription -> !existing.contains(subscription.ticketId())).count();
            run.issues().report(IssueCode.REFERENCE_DANGLING, dangling);
            return wanted.stream().filter(subscription -> existing.contains(subscription.ticketId())).toList();
        }
    }

    private record Holder(Candidate document, boolean owner) {
        String email(String ownerEmail) {
            return owner ? ownerEmail : document.email();
        }
    }

    private record Subscription(String ticketId, Instant subscribedAt, @Nullable Instant lastReadAt) {
    }
}
