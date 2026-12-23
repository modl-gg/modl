package gg.modl.minecraft.core.impl.commands.staff.punishments;

import gg.modl.minecraft.core.command.CommandOriginPolicy;
import gg.modl.minecraft.core.command.CommandSourceSettings;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.request.PlayerNameRequest;
import gg.modl.minecraft.api.http.request.PunishmentCreateRequest;
import gg.modl.minecraft.api.http.response.PlayerNameResponse;
import gg.modl.minecraft.api.http.response.PunishmentCreateResponse;
import gg.modl.minecraft.core.CommandAccessPolicy;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.boot.CoreState;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.integration.mojang.WebPlayer;
import gg.modl.minecraft.core.player.PlayerLookupService;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.staff.action.StaffActionGate;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import org.junit.jupiter.api.Test;
import revxrsal.commands.Lamp;
import revxrsal.commands.command.CommandActor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BanCommandTest {
    private static final UUID TARGET_UUID = UUID.fromString("123e4567-e89b-12d3-a456-426614174777");

    @Test
    void theBanNamesTheTargetByItsCurrentUsername() {
        List<PunishmentCreateRequest> requests = new ArrayList<>();
        Account renamed = account(Arrays.asList(
                new Account.Username("OldName", Instant.ofEpochMilli(1_000L)),
                new Account.Username("NewName", Instant.ofEpochMilli(2_000L))));
        FakeCommandActor console = FakeCommandActor.console();

        banFromConsole(renamed, requests, console, "ban NewName");

        assertEquals(1, requests.size());
        assertEquals("Issued ban on NewName", console.lastMessage());
    }

    @Test
    void aBanOfAnAccountWithoutUsernamesIsSentAndNamesTheUuid() {
        List<PunishmentCreateRequest> requests = new ArrayList<>();
        FakeCommandActor console = FakeCommandActor.console();

        banFromConsole(account(Collections.emptyList()), requests, console, "ban Ghost");

        assertEquals(1, requests.size());
        assertEquals(TARGET_UUID.toString(), requests.get(0).getTargetUuid());
        assertEquals("Issued ban on " + TARGET_UUID, console.lastMessage());
    }

    private static void banFromConsole(Account target, List<PunishmentCreateRequest> requests,
                                       FakeCommandActor console, String command) {
        FakePlatform platform = new FakePlatform();
        Cache cache = new Cache(new CachedProfileRegistry());
        MapLocaleManager localeManager = new MapLocaleManager()
                .put("config.default_reason", "No reason")
                .put("general.punishment_issued", "Issued {type} on {target}")
                .put("menus.punishment_kind.ban", "ban");
        HttpClientHolder httpClient = TestHttpClients.connected(answering(target, requests));
        PlayerTargets targets = new PlayerTargets(
                new PlayerLookupService(platform, httpClient, Runnable::run, name -> WebPlayer.invalid(), false), platform, localeManager);
        Lamp<CommandActor> lamp = gatedLamp(cache, localeManager);
        lamp.register(new BanCommand(httpClient, platform, cache, localeManager, targets));

        lamp.dispatch(console, command);
    }

    private static Account account(List<Account.Username> usernames) {
        return new Account("id", TARGET_UUID, usernames, null, null, null, null, null);
    }

    private static FakeModlHttpClient answering(Account target, List<PunishmentCreateRequest> requests) {
        return new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PlayerNameResponse> getPlayer(PlayerNameRequest request) {
                return CompletableFuture.completedFuture(new PlayerNameResponse(null, target, 200));
            }

            @Override
            public CompletableFuture<PunishmentCreateResponse> createPunishmentWithResponse(PunishmentCreateRequest request) {
                requests.add(request);
                return CompletableFuture.completedFuture(new PunishmentCreateResponse(null, "BAN00001", 201));
            }
        };
    }

    private static Lamp<CommandActor> gatedLamp(Cache cache, MapLocaleManager localeManager) {
        CommandAccessPolicy policy = new CommandAccessPolicy(
                new StaffActionGate(() -> CoreState.RUNNING, cache, localeManager, null, new CommandOriginPolicy(CommandSourceSettings.NONE)));
        Lamp.Builder<CommandActor> builder = Lamp.builder();
        policy.install(builder);
        builder.parameterTypes(types -> types.addParameterType(PlayerName.class,
                (input, context) -> PlayerName.parse(input.readString())));
        return builder.build();
    }
}
