package gg.modl.minecraft.core.impl.menus.inspect;

import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.http.response.PlayerProfileResponse;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.impl.menus.base.BaseListMenu;
import gg.modl.minecraft.core.impl.menus.util.InspectContext;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestAccounts;
import gg.modl.minecraft.core.support.TestPluginServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertSame;

class ModifyPunishmentMenuTest {
    private static final UUID VIEWER = UUID.fromString("123e4567-e89b-12d3-a456-426614174621");
    private static final UUID TARGET = UUID.fromString("123e4567-e89b-12d3-a456-426614174622");

    private final PluginServices services = TestPluginServices.install(new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())), new LocaleManager());
    private final FakePlatform platform = new FakePlatform();
    private final FakeModlHttpClient client = new FakeModlHttpClient() {
        @Override
        public CompletableFuture<PunishmentTypesResponse> getPunishmentTypes() {
            return CompletableFuture.completedFuture(new PunishmentTypesResponse(Collections.emptyList(), 200));
        }
    };

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void theHistoryShownAfterAChangeGoesBackToWhereTheStaffMemberCameFrom() throws ReflectiveOperationException {
        Consumer<CirrusPlayerWrapper> root = player -> { };
        Consumer<CirrusPlayerWrapper> reopenStaleHistory = player -> { };
        Account target = TestAccounts.account(TARGET, "Target");
        Punishment ban = Punishment.builder().id("BAN00001").typeOrdinal(2).issuerName("Console")
                .issued(Instant.ofEpochMilli(1_000L)).started(Instant.ofEpochMilli(1_000L)).build();
        ModifyPunishmentMenu menu = new ModifyPunishmentMenu(platform, client, VIEWER, "Staff",
                new InspectContext(target, 1, 0), ban, root, reopenStaleHistory);

        HistoryMenu refreshed = menu.refreshedHistory(new PlayerProfileResponse(target, 200, 1, 0));

        assertSame(root, backActionOf(refreshed));
    }

    private static Object backActionOf(HistoryMenu menu) throws ReflectiveOperationException {
        Field backAction = BaseListMenu.class.getDeclaredField("backAction");
        backAction.setAccessible(true);
        return backAction.get(menu);
    }
}
