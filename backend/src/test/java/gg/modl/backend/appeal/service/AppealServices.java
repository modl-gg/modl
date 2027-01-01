package gg.modl.backend.appeal.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.email.EmailCapability;
import gg.modl.backend.infrastructure.web.ClientNetwork;
import gg.modl.backend.appeal.data.TypedAppealCode;
import gg.modl.backend.appeal.repository.AppealCodeRepository;
import gg.modl.backend.appeal.repository.JooqAppealCodeRepository;
import gg.modl.backend.appeal.settings.AppealSettings;
import gg.modl.backend.appeal.settings.AppealSettingsService;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettingsService;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.service.PunishmentMutationService;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.access.ContactEmailPolicy;
import gg.modl.backend.ticket.repository.TicketRepository;

public final class AppealServices {
    public static final TypedAppealCode NO_CODE = new TypedAppealCode(null, ClientNetwork.identifiedBy("203.0.113.7"));

    public final AppealService appeals;
    final AppealCodeService codes;
    final AppealRules rules;
    final AppealCodeRepository storedCodes;

    public AppealServices(TicketHarness harness, PunishmentRepository punishments, PunishmentMutationService mutations,
                          PunishmentTypeService types) {
        this(harness, punishments, mutations, types, new AppealSettings(false, AppealSettings.UNLIMITED));
    }

    AppealServices(TicketHarness harness, PunishmentRepository punishments, PunishmentMutationService mutations,
                   PunishmentTypeService types, AppealSettings settings) {
        this(harness, punishments, mutations, types, settings, () -> false);
    }

    AppealServices(TicketHarness harness, PunishmentRepository punishments, PunishmentMutationService mutations,
                   PunishmentTypeService types, AppealSettings settings, EmailCapability emailDelivery) {
        SqlTestDatabase database = harness.database();
        PlayerStatusCalculator statusCalculator =
            new PlayerStatusCalculator(types, mock(OffenderThresholdSettingsService.class), database.clock());
        rules = rules(statusCalculator, types, harness.tickets(), settings);
        storedCodes = new JooqAppealCodeRepository(database.dsl(), database.unitOfWork(), database.insertIfAbsent());
        codes = new AppealCodeService(rules, storedCodes, new AppealCodeBudgets(new BucketPool()), punishments, statusCalculator,
            harness.realtime(), database.unitOfWork(), database.clock());
        appeals = new AppealService(harness.tickets(), punishments, mutations, rules, codes, harness.inserter(), harness.announcer(),
            harness.messages(), harness.appender(), harness.formIntake(), harness.assembler(), harness.links(),
            new ContactEmailPolicy(emailDelivery), types, database.unitOfWork(), database.clock());
    }

    public static AppealRules rules(PlayerStatusCalculator statusCalculator, PunishmentTypeService types, TicketRepository tickets,
                                    AppealSettings settings) {
        AppealSettingsService settingsService = mock(AppealSettingsService.class);
        when(settingsService.getAppealSettings(any())).thenReturn(settings);
        return new AppealRules(statusCalculator, types, tickets, settingsService);
    }
}
