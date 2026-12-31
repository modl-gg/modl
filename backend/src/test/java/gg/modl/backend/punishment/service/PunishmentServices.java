package gg.modl.backend.punishment.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.appeal.service.WaitingAppealCodes;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.iplookup.service.AddressForwardingMonitor;
import gg.modl.backend.iplookup.service.IpLookupService;
import gg.modl.backend.log.service.LogService;
import gg.modl.backend.maintenance.TestMaintenance;
import gg.modl.backend.player.address.AccountLinkingService;
import gg.modl.backend.player.notification.PlayerNotificationLinks;
import gg.modl.backend.player.service.LoginEnforcement;
import gg.modl.backend.player.service.PlayerLoginService;
import gg.modl.backend.player.service.PlayerPresence;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.dto.request.ReportReplyRequest;
import gg.modl.backend.punishment.enforcement.DeliveredPunishments;
import gg.modl.backend.punishment.enforcement.MuteChannelRules;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettingsService;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.enforcement.PunishmentPromotion;
import gg.modl.backend.punishment.enforcement.PunishmentRealtimePublisher;
import gg.modl.backend.punishment.repository.PunishmentStore;
import gg.modl.backend.punishment.type.PunishmentDefaultSettingsService;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.punishment.type.TestPunishmentDefaults;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.role.service.RoleAuthorization.PerformerAuthority;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.storage.repository.StorageFileRepository;
import gg.modl.backend.storage.service.StoredObjectUrlResolver;
import gg.modl.backend.support.TestAddressSettings;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.ticket.service.AppealWorkflowTransitionService;
import gg.modl.backend.ticket.service.TicketChangeAuthorizer;
import gg.modl.backend.ticket.service.TicketService;
import gg.modl.backend.voice.settings.VoiceMutePolicy;
import gg.modl.backend.webhook.WebhookPublisher;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record PunishmentServices(
    PunishmentStore store,
    PlayerStatusCalculator statusCalculator,
    IssuerNameResolver issuerNameResolver,
    PunishmentRealtimePublisher realtime,
    LogService logs,
    WebhookPublisher webhooks,
    PunishmentPromotion promotion,
    LinkedBans linkedBans,
    RestrictionPardons restrictionPardons,
    PunishmentLifecycleService lifecycle,
    PunishmentMutationService mutations,
    PlayerLoginService logins,
    MuteChannelRules muteChannelRules,
    PunishmentDefaultSettingsService punishmentDefaults
) {
    public static final String ACTING_EMAIL = "owner@example.com";

    public static PunishmentServices on(SqlTestDatabase database, PunishmentStore store, PunishmentTypeService types,
                                        OffenderThresholdSettingsService thresholds) {
        return on(database, store, types, thresholds, () -> true);
    }

    public static PunishmentServices on(SqlTestDatabase database, PunishmentStore store, PunishmentTypeService types,
                                        OffenderThresholdSettingsService thresholds, VoiceMutePolicy voiceMutes) {
        return on(database, store, types, thresholds, voiceMutes, mock(TicketService.class));
    }

    public static PunishmentServices on(SqlTestDatabase database, PunishmentStore store, PunishmentTypeService types,
                                        OffenderThresholdSettingsService thresholds, TicketService tickets) {
        return on(database, store, types, thresholds, () -> true, tickets);
    }

    private static PunishmentServices on(SqlTestDatabase database, PunishmentStore store, PunishmentTypeService types,
                                         OffenderThresholdSettingsService thresholds, VoiceMutePolicy voiceMutes,
                                         TicketService tickets) {
        PlayerStatusCalculator statusCalculator = new PlayerStatusCalculator(types, thresholds, database.clock());
        MuteChannelRules muteChannelRules = new MuteChannelRules(statusCalculator, voiceMutes);
        IssuerNameResolver issuers = new IssuerNameResolver(mock(StaffRepository.class));
        StoredObjectUrlResolver urls = mock(StoredObjectUrlResolver.class);
        when(urls.keyOf(any())).thenReturn(Optional.empty());
        PunishmentRealtimePublisher realtime = mock(PunishmentRealtimePublisher.class);
        LogService logs = mock(LogService.class);
        WebhookPublisher webhooks = mock(WebhookPublisher.class);
        RoleAuthorization roleAuthorization = mock(RoleAuthorization.class);
        when(roleAuthorization.panelPerformer(any(), any())).thenReturn(PerformerAuthority.owner(ACTING_EMAIL));
        AltBlockingParents altBlockingParents =
            new AltBlockingParents(store.punishments(), statusCalculator, TestAddressSettings.defaults());
        PunishmentPromotion promotion = new PunishmentPromotion(database.unitOfWork(), database.clock(), store.punishments(),
            store.lock(), statusCalculator, realtime, types, muteChannelRules, event -> { });
        PunishmentAmendments amendments = new PunishmentAmendments(store.punishments(), database.unitOfWork(), promotion, event -> { });
        PunishmentDefaultSettingsService punishmentDefaults = TestPunishmentDefaults.on(database);
        PunishmentIssuing issuing = new PunishmentIssuing(database.unitOfWork(), store.punishments(), types, punishmentDefaults,
            realtime, logs, webhooks);
        LinkedBans linkedBans = new LinkedBans(database.unitOfWork(), database.clock(), store.punishments(), store.lock(),
            statusCalculator, types, altBlockingParents, issuing, amendments, promotion, realtime);
        PunishmentChangePushes changePushes = new PunishmentChangePushes(database.unitOfWork(), store.punishments(), realtime);
        RestrictionPardons restrictionPardons = new RestrictionPardons(database.unitOfWork(), database.clock(), store.punishments(),
            store.lock(), statusCalculator, amendments, linkedBans, changePushes);
        PunishmentLifecycleService lifecycle = new PunishmentLifecycleService(
            database.unitOfWork(),
            database.clock(),
            store.players(),
            store.punishments(),
            store.lock(),
            new EvidenceFileAttachments(urls, mock(StorageFileRepository.class)),
            tickets,
            types,
            new PunishmentDurationCalculator(thresholds, statusCalculator),
            issuers,
            mock(PermissionService.class),
            roleAuthorization,
            mock(MinecraftIssuerAuthorizer.class),
            changePushes,
            promotion,
            amendments,
            issuing,
            linkedBans);
        PunishmentMutationService mutations = new PunishmentMutationService(
            database.unitOfWork(),
            database.clock(),
            store.punishments(),
            types,
            tickets,
            mock(AppealWorkflowTransitionService.class),
            issuers,
            lifecycle,
            linkedBans,
            promotion,
            changePushes,
            statusCalculator,
            mock(TicketChangeAuthorizer.class),
            amendments,
            new MuteChannelPushes(database.unitOfWork(), store.punishments(), realtime));
        PlayerPresence presence = new PlayerPresence(database.unitOfWork(), store.players(), mock(RealtimeEventPublisher.class));
        PlayerLoginService logins = new PlayerLoginService(
            database.unitOfWork(),
            database.clock(),
            TestMaintenance.none(),
            store.players(),
            statusCalculator,
            altBlockingParents,
            new DeliveredPunishments(statusCalculator, types, issuers, muteChannelRules),
            new LoginEnforcement(database.clock(), presence, store.punishments(), restrictionPardons, promotion, linkedBans,
                mock(AccountLinkingService.class), mock(IpLookupService.class), mock(AddressForwardingMonitor.class)),
            lifecycle,
            presence,
            new PlayerNotificationLinks(mock(PublicUrls.class)),
            mock(WaitingAppealCodes.class));
        return new PunishmentServices(store, statusCalculator, issuers, realtime, logs, webhooks, promotion, linkedBans,
            restrictionPardons, lifecycle, mutations, logins, muteChannelRules, punishmentDefaults);
    }

    public String issueFromPanel(Server server, UUID playerUuid, PunishmentIssuer issuer, CreatePunishmentRequest request) {
        return issueFromPanel(server, playerUuid, issuer, request, null);
    }

    public String issueFromPanel(Server server, UUID playerUuid, PunishmentIssuer issuer, CreatePunishmentRequest request,
                                 @Nullable ReportReplyRequest reportReply) {
        return lifecycle.createPanelPunishment(server, playerUuid, ACTING_EMAIL, issuer, request, reportReply);
    }
}
