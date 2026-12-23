package gg.modl.minecraft.core.impl.commands.staff.punishments;

import gg.modl.minecraft.core.command.CommandOriginPolicy;
import gg.modl.minecraft.core.command.CommandSourceSettings;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.ApiClientException;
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
import gg.modl.minecraft.core.util.ApiFailures;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import revxrsal.commands.Lamp;
import revxrsal.commands.command.CommandActor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KickCommandTest {
    private static final UUID TARGET_UUID = UUID.fromString("123e4567-e89b-12d3-a456-426614174888");
    private static final String TARGET_NAME = "Wanderer";
    private static final String NOT_ONLINE = "That player is not online.";

    @Test
    void aKickOfAPlayerWhoIsNotOnlineIsRefusedWithoutReachingThePanel() {
        List<PunishmentCreateRequest> requests = new ArrayList<>();
        FakeCommandActor console = FakeCommandActor.console();

        kickFromConsole(new FakePlatform(), answering(requests, null), console, "kick " + TARGET_NAME + " x");

        assertTrue(requests.isEmpty());
        assertEquals(Collections.singletonList(NOT_ONLINE), console.messages());
    }

    @Test
    void aKickOfAnOnlinePlayerIsSentForThatPlayer() {
        List<PunishmentCreateRequest> requests = new ArrayList<>();
        FakeCommandActor console = FakeCommandActor.console();
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(TARGET_UUID, TARGET_NAME, true));

        kickFromConsole(platform, answering(requests, null), console, "kick " + TARGET_NAME + " x");

        assertEquals(1, requests.size());
        assertEquals(TARGET_UUID.toString(), requests.get(0).getTargetUuid());
        assertEquals("Issued kick on " + TARGET_NAME, console.lastMessage());
    }

    @Test
    void aPanelRefusalBecauseThePlayerLeftSaysThePlayerIsNotOnline() {
        List<PunishmentCreateRequest> requests = new ArrayList<>();
        FakeCommandActor console = FakeCommandActor.console();
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(TARGET_UUID, TARGET_NAME, true));
        ApiClientException offline = new ApiClientException(409, "This player is not online",
                ApiFailures.PUNISHMENT_TARGET_OFFLINE);

        kickFromConsole(platform, answering(requests, offline), console, "kick " + TARGET_NAME + " x");

        assertEquals(1, requests.size());
        assertEquals(NOT_ONLINE, console.lastMessage());
    }

    private static void kickFromConsole(FakePlatform platform, FakeModlHttpClient client, FakeCommandActor console,
                                        String command) {
        Cache cache = new Cache(new CachedProfileRegistry());
        MapLocaleManager localeManager = new MapLocaleManager()
                .put("config.default_reason", "No reason")
                .put("general.punishment_issued", "Issued {type} on {target}")
                .put("menus.punishment_kind.kick", "kick")
                .put(ApiFailures.PLAYER_NOT_ONLINE_KEY, NOT_ONLINE);
        HttpClientHolder httpClient = TestHttpClients.connected(client);
        PlayerTargets targets = new PlayerTargets(
                new PlayerLookupService(platform, httpClient, Runnable::run, name -> WebPlayer.invalid(), false), platform, localeManager);
        Lamp<CommandActor> lamp = gatedLamp(cache, localeManager);
        lamp.register(new KickCommand(httpClient, platform, cache, localeManager, targets));

        lamp.dispatch(console, command);
    }

    private static FakeModlHttpClient answering(List<PunishmentCreateRequest> requests,
                                                @Nullable ApiClientException refusal) {
        Account known = new Account("id", TARGET_UUID,
                Collections.singletonList(new Account.Username(TARGET_NAME, Instant.ofEpochMilli(1_000L))),
                null, null, null, null, null);
        return new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PlayerNameResponse> getPlayer(PlayerNameRequest request) {
                return CompletableFuture.completedFuture(new PlayerNameResponse(null, known, 200));
            }

            @Override
            public CompletableFuture<PunishmentCreateResponse> createPunishmentWithResponse(PunishmentCreateRequest request) {
                requests.add(request);
                if (refusal == null) return CompletableFuture.completedFuture(new PunishmentCreateResponse(null, "KICK0001", 201));
                CompletableFuture<PunishmentCreateResponse> refused = new CompletableFuture<>();
                refused.completeExceptionally(refusal);
                return refused;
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
