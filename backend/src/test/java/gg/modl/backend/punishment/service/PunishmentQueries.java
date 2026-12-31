package gg.modl.backend.punishment.service;

import static org.mockito.Mockito.mock;

import gg.modl.backend.appeal.service.AppealServices;
import gg.modl.backend.appeal.settings.AppealSettings;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.punishment.enforcement.MuteChannelRules;
import gg.modl.backend.punishment.enforcement.TestMuteChannelRules;
import gg.modl.backend.punishment.view.MinecraftEvidenceLinks;
import gg.modl.backend.punishment.view.MinecraftPunishmentViews;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.service.EvidenceUploadTokenService;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.backend.ticket.repository.TicketRepository;

final class PunishmentQueries {
    static final String PANEL = "https://panel.example.com";

    final TicketRepository tickets = mock(TicketRepository.class);
    final EvidenceUploadTokenService uploadTokens = mock(EvidenceUploadTokenService.class);
    final AppealSettings appealSettings = AppealSettings.defaults();
    final PunishmentQueryService service;

    PunishmentQueries(LifecycleHarness harness) {
        StoredMediaLinks mediaLinks = new StoredMediaLinks(mock(ObjectStorage.class));
        PublicUrls urls = new PublicUrls(new InstanceProperties(PANEL, null, null, null, null, null),
            mock(InstanceContext.class), 8080);
        MuteChannelRules channels = TestMuteChannelRules.enforcing(harness.statusCalculator);
        service = new PunishmentQueryService(harness.clock, harness.players, harness.punishments, harness.statusCalculator,
            harness.types.types(), harness.types.thresholds(),
            new PunishmentDurationCalculator(harness.types.thresholds(), harness.statusCalculator),
            uploadTokens, harness.issuers, tickets, mediaLinks,
            new MinecraftPunishmentViews(harness.statusCalculator, new MinecraftEvidenceLinks(mediaLinks, urls), channels), channels,
            AppealServices.rules(harness.statusCalculator, harness.types.types(), tickets, appealSettings));
    }
}
