package gg.modl.backend.ticket;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.unit.WriteAttemptHook;
import gg.modl.backend.email.EmailCapability;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.attach.AttachableMedia;
import gg.modl.backend.media.attach.MediaAttachRule;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.player.sync.StaffNotices;
import gg.modl.backend.player.sync.SyncProtoFactory;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.replay.repository.JooqReplayRepository;
import gg.modl.backend.replay.service.AttachableReplays;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.storage.repository.StorageFile;
import gg.modl.backend.ticket.form.FormIntake;
import gg.modl.backend.ticket.service.ReplyActions;
import gg.modl.backend.ticket.settings.DefaultQuickResponses;
import gg.modl.backend.ticket.settings.QuickResponseSettingsService;
import gg.modl.backend.ticket.settings.TicketFormSettings.TicketForm;
import gg.modl.backend.ticket.settings.TicketFormSettingsService;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.staff.service.OwnerStaffRecords;
import gg.modl.backend.staff.service.StaffChanges;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.storage.repository.StorageFileRepository;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.backend.storage.service.StoredObjectUrlResolver;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.media.JooqTicketMediaRepository;
import gg.modl.backend.ticket.repository.JooqTicketRepository;
import gg.modl.backend.ticket.access.JooqTicketVerificationRepository;
import gg.modl.backend.ticket.media.TicketMediaRepository;
import gg.modl.backend.ticket.service.AppealWorkflowTransitionService;
import gg.modl.backend.ticket.assignment.AssigneeNames;
import gg.modl.backend.ticket.access.ContactEmailPolicy;
import gg.modl.backend.ticket.service.MinecraftTicketService;
import gg.modl.backend.ticket.service.PlayerTicketVisibility;
import gg.modl.backend.ticket.assignment.TicketAssigneeReplacement;
import gg.modl.backend.ticket.assignment.TicketAssignmentService;
import gg.modl.backend.ticket.service.TicketClosureListener;
import gg.modl.backend.ticket.access.PublicRecordAccessService;
import gg.modl.backend.ticket.service.ReportCloser;
import gg.modl.backend.ticket.access.TicketAccessKeys;
import gg.modl.backend.ticket.service.TicketChangeAuthorizer;
import gg.modl.backend.ticket.content.TicketContentService;
import gg.modl.backend.ticket.access.TicketEmailVerificationService;
import gg.modl.backend.ticket.media.TicketEvidenceService;
import gg.modl.backend.ticket.service.TicketInserter;
import gg.modl.backend.ticket.media.TicketMediaViews;
import gg.modl.backend.ticket.content.TicketMessages;
import gg.modl.backend.ticket.notification.TicketNotificationService;
import gg.modl.backend.ticket.notification.TicketOpenedAnnouncer;
import gg.modl.backend.ticket.notification.TicketPanelInvalidation;
import gg.modl.backend.ticket.service.TicketPublicLinks;
import gg.modl.backend.ticket.service.TicketReplyAppender;
import gg.modl.backend.ticket.service.TicketReplyService;
import gg.modl.backend.ticket.service.TicketResponseAssembler;
import gg.modl.backend.ticket.service.TicketService;
import gg.modl.backend.ticket.assignment.TicketSubscriptionService;
import gg.modl.backend.ticket.media.TicketUploads;
import gg.modl.backend.webhook.WebhookPublisher;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;

public record TicketHarness(
    SqlTestDatabase database,
    JooqTicketRepository tickets,
    JooqTicketVerificationRepository verifications,
    StaffRepository staff,
    StorageFileRepository storageFiles,
    TicketFormSettingsService forms,
    PunishmentRepository punishments,
    WebhookPublisher webhooks,
    RealtimeEventPublisher realtime,
    TicketNotificationService notifications,
    TicketEmailVerificationService verificationService,
    PanelActionAuditor auditor,
    TicketClosureListener closures,
    IssuerNameResolver issuerNames
) implements AutoCloseable {
    public static final Instant NOW = SqlTestDatabase.START;
    public static final String ACCESS_KEY = "k3y-0f-th3-t1ck3t-k3y-0f-th3-t1ck3t-k3y-0f";
    public static final String OBJECTS_PREFIX = "/v1/storage/objects/";
    public static final String UPLOAD_KEY = StorageNamespace.KEY_PREFIX + "tickets/new/shot.png";
    public static final String UPLOAD_URL = OBJECTS_PREFIX + UPLOAD_KEY;
    public static final String STAFF_TICKETS = "https://panel.example.com/panel/tickets/";

    private static final EmailCapability DELIVERY = () -> true;

    public static TicketHarness start(DialectTarget target, Path dataDirectory) {
        return start(target, dataDirectory, WriteAttemptHook.NONE);
    }

    public static TicketHarness start(DialectTarget target, Path dataDirectory, WriteAttemptHook hook) {
        SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, hook);
        StorageFileRepository storageFiles = mock(StorageFileRepository.class);
        when(storageFiles.markAttached(any())).thenAnswer(invocation -> invocation.<Collection<String>>getArgument(0).size());
        when(storageFiles.findByKeys(any())).thenAnswer(invocation -> invocation.<Collection<String>>getArgument(0).stream()
            .map(key -> new StorageFile(key, null, 1, null, null, NOW)).toList());
        return new TicketHarness(
            database,
            new JooqTicketRepository(database.dsl(), database.unitOfWork(), database.insertIfAbsent(), database.upserts(), database.childRows(),
                database.jsonColumns()),
            new JooqTicketVerificationRepository(database.dsl(), database.childRows(), database.unitOfWork()),
            mock(StaffRepository.class),
            storageFiles,
            mock(TicketFormSettingsService.class),
            mock(PunishmentRepository.class),
            mock(WebhookPublisher.class),
            mock(RealtimeEventPublisher.class),
            mock(TicketNotificationService.class),
            mock(TicketEmailVerificationService.class),
            mock(PanelActionAuditor.class),
            mock(TicketClosureListener.class),
            mock(IssuerNameResolver.class));
    }

    public static StoredObjectUrlResolver localUrls() {
        StoredObjectUrlResolver resolver = mock(StoredObjectUrlResolver.class);
        when(resolver.keyOf(any())).thenAnswer(invocation -> {
            String url = invocation.getArgument(0);
            return url != null && url.startsWith(OBJECTS_PREFIX)
                ? Optional.of(url.substring(OBJECTS_PREFIX.length()))
                : Optional.empty();
        });
        return resolver;
    }

    public TicketContentService content() {
        return new TicketContentService(localUrls());
    }

    public TicketMessages messages() {
        return new TicketMessages(content());
    }

    public TicketUploads uploads() {
        return new TicketUploads(localUrls(), storageFiles);
    }

    public FormIntake formIntake() {
        StorageLimitPolicy limits = mock(StorageLimitPolicy.class);
        when(limits.acceptsVisitorFiles()).thenReturn(true);
        return new FormIntake(content(), uploads(), limits);
    }

    public void offerForm(String category, TicketForm form) {
        when(forms.getFormByType(any(), eq(category))).thenReturn(form);
    }

    public TicketEvidenceService evidence() {
        return evidence(List.of());
    }

    public TicketEvidenceService evidence(List<AttachableMedia> media) {
        return new TicketEvidenceService(tickets, new JooqTicketMediaRepository(database.dsl(), database.insertIfAbsent()),
            new MediaAttachRule(media), database.unitOfWork(), database.clock(), event -> { }, panelInvalidation());
    }

    public TicketInserter inserter() {
        IdGenerator ids = new IdGenerator();
        return new TicketInserter(ids, new TicketAccessKeys(ids), tickets, database.unitOfWork());
    }

    public TicketOpenedAnnouncer announcer() {
        PublicUrls urls = mock(PublicUrls.class);
        when(urls.staffTicket(any())).thenAnswer(invocation -> STAFF_TICKETS + invocation.getArgument(0));
        return new TicketOpenedAnnouncer(database.unitOfWork(), webhooks, realtime, new SyncProtoFactory(),
            new StaffNotices(database.clock(), urls, mock(PlayerStatusCalculator.class)), panelInvalidation());
    }

    public TicketPanelInvalidation panelInvalidation() {
        return new TicketPanelInvalidation(database.unitOfWork(), realtime);
    }

    public TicketPublicLinks links() {
        PublicUrls urls = mock(PublicUrls.class);
        when(urls.ticket(any(), any())).thenAnswer(invocation ->
            "https://panel.example.com/ticket/" + invocation.getArgument(0) + "?key=" + invocation.getArgument(1));
        JooqReplayRepository replays = new JooqReplayRepository(database.dsl(), database.jsonColumns(), database.dialect(),
            database.childRows());
        return new TicketPublicLinks(urls, new TicketMediaViews(new JooqTicketMediaRepository(database.dsl(), database.insertIfAbsent()),
            List.of(new AttachableReplays(replays))));
    }

    public TicketHarness withTickets(JooqTicketRepository replacement) {
        return new TicketHarness(database, replacement, verifications, staff, storageFiles, forms, punishments, webhooks,
            realtime, notifications, verificationService, auditor, closures, issuerNames);
    }

    public TicketHarness withStaff(StaffRepository replacement) {
        return new TicketHarness(database, tickets, verifications, replacement, storageFiles, forms, punishments, webhooks,
            realtime, notifications, verificationService, auditor, closures, issuerNames);
    }

    public TicketResponseAssembler assembler() {
        return new TicketResponseAssembler(staff, links(), new StoredMediaLinks(mock(ObjectStorage.class)),
            new TicketMediaViews(mock(TicketMediaRepository.class), List.of()), tickets -> Set.of());
    }

    public TicketService ticketService() {
        return ticketService(mock(TicketChangeAuthorizer.class));
    }

    public TicketService ticketService(TicketChangeAuthorizer changeAuthorizer) {
        return new TicketService(tickets, assembler(), links(), forms, notifications, inserter(), content(), messages(),
            uploads(), formIntake(), announcer(), new ContactEmailPolicy(DELIVERY), changeAuthorizer, transitions(),
            reportCloser(),
            replyActions(),
            appender(),
            assigneeReplacement(),
            panelInvalidation(),
            auditor,
            closures,
            issuerNames,
            database.unitOfWork(),
            database.clock());
    }

    public ReportCloser reportCloser() {
        return new ReportCloser(tickets, appender(), notifications, panelInvalidation(), database.unitOfWork(),
            database.clock());
    }

    public static ReplyActions replyActions() {
        QuickResponseSettingsService quickResponses = mock(QuickResponseSettingsService.class);
        when(quickResponses.getQuickResponseSettingsState(any()))
            .thenReturn(new VersionedSettings<>(DefaultQuickResponses.create(), 1, null));
        return new ReplyActions(quickResponses);
    }

    public TicketReplyAppender appender() {
        return new TicketReplyAppender(tickets, uploads());
    }

    public TicketReplyService replyService() {
        return replyService(mock(TicketChangeAuthorizer.class));
    }

    public TicketReplyService replyService(TicketChangeAuthorizer changeAuthorizer) {
        return new TicketReplyService(tickets, messages(), appender(), uploads(), changeAuthorizer,
            auditor, database.unitOfWork(), database.clock());
    }

    public MinecraftTicketService minecraftService() {
        return minecraftService(mock(MinecraftIssuerAuthorizer.class));
    }

    public MinecraftTicketService minecraftService(MinecraftIssuerAuthorizer issuerAuthorizer) {
        return minecraftService(issuerAuthorizer, event -> {
        });
    }

    public MinecraftTicketService minecraftService(MinecraftIssuerAuthorizer issuerAuthorizer, ApplicationEventPublisher events) {
        return minecraftService(evidence(), issuerAuthorizer, events);
    }

    public MinecraftTicketService minecraftService(TicketEvidenceService evidence) {
        return minecraftService(evidence, mock(MinecraftIssuerAuthorizer.class), event -> {
        });
    }

    private MinecraftTicketService minecraftService(TicketEvidenceService evidence, MinecraftIssuerAuthorizer issuerAuthorizer,
                                                    ApplicationEventPublisher events) {
        PublicRecordAccessService access = new PublicRecordAccessService(
            new TicketAccessKeys(new IdGenerator()), verificationService, DELIVERY, visibility());
        return new MinecraftTicketService(tickets, inserter(), evidence, announcer(), links(), access, issuerAuthorizer,
            messages(), panelInvalidation(), reportCloser(), closures, visibility(), events, database.unitOfWork(),
            database.clock());
    }

    public AppealWorkflowTransitionService transitions() {
        return new AppealWorkflowTransitionService(tickets, punishments, notifications, messages(), appender(),
            replyActions(), panelInvalidation(), database.unitOfWork(), database.clock());
    }

    public static PlayerTicketVisibility visibility() {
        return new PlayerTicketVisibility(tickets -> Set.of());
    }

    public AssigneeNames assigneeNames() {
        return new AssigneeNames(staff, owners(), database.clock());
    }

    public TicketAssigneeReplacement assigneeReplacement() {
        return new TicketAssigneeReplacement(tickets, assigneeNames());
    }

    public TicketAssignmentService assignments(TicketChangeAuthorizer changeAuthorizer) {
        return new TicketAssignmentService(tickets, assigneeNames(), changeAuthorizer, auditor, panelInvalidation(),
            database.unitOfWork(), database.clock());
    }

    public TicketSubscriptionService subscriptions() {
        return new TicketSubscriptionService(staff, owners(), tickets, assigneeNames(), database.unitOfWork(), database.clock());
    }

    private OwnerStaffRecords owners() {
        return new OwnerStaffRecords(staff, mock(StaffChanges.class), database.clock());
    }

    public static Ticket.TicketBuilder ticket(String id) {
        return Ticket.builder()
            .id(id)
            .type(TicketCategory.SUPPORT)
            .status(TicketStatus.OPEN)
            .subject("Need help")
            .publicAccessKey(ACCESS_KEY)
            .created(NOW)
            .updatedAt(NOW);
    }

    public static TicketReply.TicketReplyBuilder reply(String id) {
        return TicketReply.builder().id(id).name("Player").content("content of " + id).type("user").created(NOW);
    }

    public void insert(Ticket.TicketBuilder... builders) {
        database.unitOfWork().write(() -> {
            for (Ticket.TicketBuilder builder : builders) {
                if (!tickets.insertIfAbsent(builder.build())) {
                    throw new IllegalStateException("The fixture ticket already exists");
                }
            }
        });
    }

    public Ticket stored(String id) {
        return tickets.findById(id).orElseThrow();
    }

    @Override
    public void close() {
        database.close();
    }
}
