package gg.modl.backend.player.service;

import gg.modl.backend.voice.repository.JooqVoiceExemptionRepository;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.iplookup.service.AddressForwardingMonitor;
import gg.modl.backend.iplookup.service.IpLookupService;
import gg.modl.backend.log.service.LogService;
import gg.modl.backend.maintenance.TestMaintenance;
import gg.modl.backend.player.PunishmentStore;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.settings.service.OffenderThresholdSettingsService;
import gg.modl.backend.settings.service.PunishmentTypeService;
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

public record PunishmentServices(
    PunishmentStore store,
    PlayerStatusCalculator statusCalculator,
    IssuerNameResolver issuerNameResolver,
    PunishmentRealtimePublisher realtime,
    PunishmentLifecycleService lifecycle,
    PunishmentMutationService mutations,
    PlayerLoginService logins,
    MuteChannelRules muteChannelRules
) {
    public static PunishmentServices on(SqlTestDatabase database, PunishmentStore store, PunishmentTypeService types,
                                        OffenderThresholdSettingsService thresholds) {
        return on(database, store, types, thresholds, () -> true);
    }

    public static PunishmentServices on(SqlTestDatabase database, PunishmentStore store, PunishmentTypeService types,
                                        OffenderThresholdSettingsService thresholds, VoiceMutePolicy voiceMutes) {
        PlayerStatusCalculator statusCalculator = new PlayerStatusCalculator(types, thresholds, database.clock());
        MuteChannelRules muteChannelRules = new MuteChannelRules(statusCalculator, voiceMutes);
        IssuerNameResolver issuers = new IssuerNameResolver(mock(StaffRepository.class));
        StoredObjectUrlResolver urls = mock(StoredObjectUrlResolver.class);
        when(urls.keyOf(any())).thenReturn(Optional.empty());
        PunishmentRealtimePublisher realtime = mock(PunishmentRealtimePublisher.class);
        TicketService tickets = mock(TicketService.class);
        AltBlockingParents altBlockingParents =
            new AltBlockingParents(store.punishments(), statusCalculator, TestAddressSettings.defaults());
        PunishmentAmendments amendments = new PunishmentAmendments(store.punishments(), database.unitOfWork(), event -> { });
        PunishmentLifecycleService lifecycle = new PunishmentLifecycleService(
            database.unitOfWork(),
            database.clock(),
            store.players(),
            store.punishments(),
            store.lock(),
            new EvidenceFileAttachments(urls, mock(StorageFileRepository.class)),
            tickets,
            statusCalculator,
            types,
            new PunishmentDurationCalculator(types, thresholds, statusCalculator),
            issuers,
            mock(PermissionService.class),
            mock(RoleAuthorization.class),
            mock(WebhookPublisher.class),
            realtime,
            mock(LogService.class),
            new PunishmentPromotion(database.unitOfWork(), database.clock(), store.punishments(), store.lock(), statusCalculator,
                realtime, types, muteChannelRules),
            mock(MinecraftIssuerAuthorizer.class),
            altBlockingParents,
            amendments);
        PunishmentMutationService mutations = new PunishmentMutationService(
            database.unitOfWork(),
            database.clock(),
            store.punishments(),
            tickets,
            mock(AppealWorkflowTransitionService.class),
            issuers,
            lifecycle,
            realtime,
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
            new LoginEnforcement(database.clock(), presence, store.punishments(), lifecycle, mock(AccountLinkingService.class),
                mock(IpLookupService.class), mock(AddressForwardingMonitor.class)),
            lifecycle,
            presence,
            new PlayerNotificationLinks(mock(PublicUrls.class)),
            new JooqVoiceExemptionRepository(database.dsl()));
        return new PunishmentServices(store, statusCalculator, issuers, realtime, lifecycle, mutations, logins,
            muteChannelRules);
    }
}
