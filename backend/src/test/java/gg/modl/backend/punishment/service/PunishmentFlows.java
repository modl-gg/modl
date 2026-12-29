package gg.modl.backend.punishment.service;

import static org.mockito.Mockito.mock;

import gg.modl.backend.audit.service.AuditService;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.log.repository.JooqAuditLogRepository;
import gg.modl.backend.player.dto.response.LoginCheckResult;
import gg.modl.backend.player.notification.PlayerNotificationLinks;
import gg.modl.backend.player.service.MinecraftLogin;
import gg.modl.backend.player.service.PlayerPresence;
import gg.modl.backend.player.sync.MinecraftSyncService;
import gg.modl.backend.player.sync.MinecraftSyncService.OnlinePlayerInput;
import gg.modl.backend.player.sync.SyncActiveStaffService;
import gg.modl.backend.player.sync.SyncPunishmentEntry;
import gg.modl.backend.player.sync.SyncResult;
import gg.modl.backend.player.sync.SyncStaffEventService;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.dto.response.SimplePunishmentView;
import gg.modl.backend.punishment.repository.PunishmentStore;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

final class PunishmentFlows {
    static final PunishmentIssuer MOD = PunishmentIssuer.staff("Mod", null);
    static final PunishmentIssuer MODERATOR = PunishmentIssuer.staff("Moderator", "staff-1");
    static final PunishmentIssuer OWNER_ISSUER = PunishmentIssuer.staff("owner@example.com", null);
    static final long DAY = Duration.ofDays(1).toMillis();

    private final Server server;
    private final PunishmentTypesFixture types;

    PunishmentFlows(Server server, PunishmentTypesFixture types) {
        this.server = server;
        this.types = types;
    }

    PunishmentServices services(SqlTestDatabase database) {
        return PunishmentServices.on(database, PunishmentStore.on(database), types.types(), types.thresholds());
    }

    AuditService audit(SqlTestDatabase database, PunishmentServices services) {
        return new AuditService(database.unitOfWork(), services.store().punishments(),
            new JooqAuditLogRepository(database.dsl(), database.unitOfWork(), database.sequencer(), database.jsonColumns()),
            types.types(), services.lifecycle(), services.mutations(), services.issuerNameResolver(), database.clock());
    }

    List<SimplePunishmentView> login(PunishmentServices services, String player) {
        return loginResult(services, player).activePunishments();
    }

    LoginCheckResult loginResult(PunishmentServices services, String player) {
        return services.logins().check(server, MinecraftLogin.of(PunishmentStore.uuidOf(player), "Player_" + player, null, null, null));
    }

    SyncResult sync(SqlTestDatabase database, PunishmentServices services, List<String> online) {
        return runSync(syncService(database, services, mock(StaffRepository.class)), database, online);
    }

    SyncResult runSync(MinecraftSyncService sync, SqlTestDatabase database, List<String> online) {
        return runSync(sync, database, online, null);
    }

    SyncResult runSync(MinecraftSyncService sync, SqlTestDatabase database, List<String> online,
                       @Nullable String serverName) {
        List<OnlinePlayerInput> inputs = online.stream()
            .map(player -> new OnlinePlayerInput(PunishmentStore.uuidOf(player).toString(), "Player", null))
            .toList();
        return sync.sync(server, database.clock().instant().minusSeconds(30).toString(), inputs, serverName);
    }

    MinecraftSyncService syncService(SqlTestDatabase database, PunishmentServices services, StaffRepository staff) {
        return new MinecraftSyncService(
            database.unitOfWork(),
            database.clock(),
            services.store().players(),
            services.store().punishments(),
            staff,
            services.statusCalculator(),
            types.types(),
            services.promotion(),
            services.issuerNameResolver(),
            mock(SyncStaffEventService.class),
            mock(SyncActiveStaffService.class),
            mock(PublicUrls.class),
            new PlayerNotificationLinks(mock(PublicUrls.class)),
            presence(database, services),
            services.muteChannelRules());
    }

    private static PlayerPresence presence(SqlTestDatabase database, PunishmentServices services) {
        return new PlayerPresence(database.unitOfWork(), services.store().players(), mock(RealtimeEventPublisher.class));
    }

    static CreatePunishmentRequest request(int ordinal, String severity, Map<String, Object> data, Long duration) {
        return new CreatePunishmentRequest("Mod", null, PunishmentIssuerKind.STAFF, ordinal, null, null, null, severity, null, data, "Rule broken", duration);
    }

    static List<String> idsOf(List<SyncPunishmentEntry> entries) {
        return entries.stream().map(entry -> entry.punishment().id()).toList();
    }
}
