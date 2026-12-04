package gg.modl.backend.player.service;

import static gg.modl.backend.player.PunishmentStore.BAN;
import static gg.modl.backend.player.PunishmentStore.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.StatWipeDeliveries;
import gg.modl.backend.network.StatWipeDeliveriesFixture;
import gg.modl.backend.player.PunishmentStore;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentData;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.service.PunishmentQueryService.PunishmentOperationResult;
import gg.modl.backend.player.service.PunishmentQueryService.PunishmentOperationStatus;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.io.TempDir;

class StatWipeAcknowledgementRetryContractTest {
    private static final String WIPE = "WIPE0001";
    private static final Duration BAN_LENGTH = Duration.ofMinutes(10);

    private final Server server = TestServers.server("Demo", "owner@example.com");
    private final PunishmentTypesFixture types = new PunishmentTypesFixture();

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void retriedAcknowledgementsSettleOnlyServersWhoseAcknowledgementWasAccepted(DialectTarget target) {
        RetryInjection retries = new RetryInjection();
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, retries)) {
            PunishmentStore store = PunishmentStore.on(database);
            PunishmentServices services = PunishmentServices.on(database, store, types.types(), types.thresholds());
            store.issue(store.addPlayer("wiped"), wipingBan(), ResolvedCategory.BAN);
            StatWipeDeliveries deliveries = StatWipeDeliveriesFixture.deliveredTo(database.clock(), WIPE, "lobby", "survival");
            StatWipeAcknowledgements acknowledgements = new StatWipeAcknowledgements(deliveries, services.mutations());

            assertThat(acknowledge(acknowledgements, "lobby").message()).isEqualTo(PunishmentMutationService.STAT_WIPE_NOT_DUE);

            database.clock().advance(BAN_LENGTH.plusMinutes(1));
            PunishmentOperationResult survival = acknowledge(acknowledgements, "survival");

            assertThat(survival.status()).isEqualTo(PunishmentOperationStatus.NO_OP);
            assertThat(survival.message()).isEqualTo(PunishmentMutationService.STAT_WIPE_AWAITING_OTHER_SERVERS);
            assertThat(store.punishment(WIPE).data().statWipeCompleted()).isFalse();

            assertThat(acknowledge(acknowledgements, "lobby").status()).isEqualTo(PunishmentOperationStatus.SUCCESS);
            assertThat(store.punishment(WIPE).data().statWipeCompleted()).isTrue();
            assertThat(retries.injected()).isPositive();
        }
    }

    private PunishmentOperationResult acknowledge(StatWipeAcknowledgements acknowledgements, String serverName) {
        return acknowledgements.acknowledge(server, WIPE,
            new MinecraftCredential(ServerKeyScope.BEHIND_PROXY, serverName + "-key", serverName), null);
    }

    private static Punishment wipingBan() {
        Map<String, Object> data = new HashMap<>(Map.of(
            PunishmentData.DURATION, BAN_LENGTH.toMillis(),
            PunishmentData.WIPE_AFTER_EXPIRY, true));
        return new Punishment(WIPE, BAN, "Mod", null, PunishmentIssuerKind.STAFF, NOW, NOW,
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), data);
    }
}
