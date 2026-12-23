package gg.modl.minecraft.core.impl.commands.staff.punishments;

import gg.modl.minecraft.api.VoiceScope;
import gg.modl.minecraft.core.command.CommandOriginPolicy;
import gg.modl.minecraft.core.command.CommandSourceSettings;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.request.PlayerNameRequest;
import gg.modl.minecraft.api.http.request.PunishmentCreateRequest;
import gg.modl.minecraft.api.http.response.PlayerNameResponse;
import gg.modl.minecraft.api.http.response.PunishmentCreateResponse;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.CommandAccessPolicy;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.boot.CoreState;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.mute.MuteLedgers;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishCommandTest {
    private static final UUID TARGET_UUID = UUID.fromString("123e4567-e89b-12d3-a456-426614174778");
    private static final int CHEATING_ORDINAL = 12, BAD_SKIN_ORDINAL = 13;

    @Test
    void theReasonIsSentOnlyAsTheReasonAndNotAsAStaffNote() {
        List<PunishmentCreateRequest> requests = new ArrayList<>();

        punishFromConsole(requests, "punish Steve Cheating killaura");

        assertEquals(1, requests.size());
        PunishmentCreateRequest request = requests.get(0);
        assertEquals("killaura", request.getReason());
        assertEquals(CHEATING_ORDINAL, request.getTypeOrdinal());
        assertTrue(request.getNotes().isEmpty());
    }

    @Test
    void aSkinRestrictedTypeLeavesTheBlockedIdentityToTheBackend() {
        List<PunishmentCreateRequest> requests = new ArrayList<>();

        punishFromConsole(requests, "punish Steve Bad Skin");

        assertEquals(1, requests.size());
        assertFalse(requests.get(0).getData().containsKey("blockedSkin"));
        assertFalse(requests.get(0).getData().containsKey("blockedName"));
    }

    private static void punishFromConsole(List<PunishmentCreateRequest> requests, String command) {
        FakePlatform platform = new FakePlatform();
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        MapLocaleManager localeManager = new MapLocaleManager()
                .put("general.punishment_issued", "Issued {type} on {target}");
        HttpClientHolder httpClient = TestHttpClients.connected(answering(requests));
        PlayerTargets targets = new PlayerTargets(
                new PlayerLookupService(platform, httpClient, Runnable::run, false), platform, localeManager);
        StaffActionGate gate = new StaffActionGate(() -> CoreState.RUNNING, cache, localeManager, null,
                new CommandOriginPolicy(CommandSourceSettings.NONE));
        PunishCommand punishCommand = new PunishCommand(httpClient, platform, cache, localeManager, targets, gate);
        punishCommand.updatePunishmentTypesCache(Arrays.asList(cheating(), badSkin()));
        Lamp<CommandActor> lamp = gatedLamp(gate);
        lamp.register(punishCommand);

        lamp.dispatch(FakeCommandActor.console(), command);
    }

    private static PunishmentTypesResponse.PunishmentTypeData cheating() {
        return new PunishmentTypesResponse.PunishmentTypeData("Cheating", "GAMEPLAY", "", "", null, null, null,
                null, null, null, null, null, CHEATING_ORDINAL, CHEATING_ORDINAL, true, VoiceScope.UNKNOWN);
    }

    private static PunishmentTypesResponse.PunishmentTypeData badSkin() {
        return new PunishmentTypesResponse.PunishmentTypeData("Bad Skin", "SOCIAL", "", "", null, null, null,
                null, null, null, true, null, BAD_SKIN_ORDINAL, BAD_SKIN_ORDINAL, true, VoiceScope.UNKNOWN);
    }

    private static FakeModlHttpClient answering(List<PunishmentCreateRequest> requests) {
        Account target = new Account("id", TARGET_UUID,
                Collections.singletonList(new Account.Username("Steve", Instant.ofEpochMilli(1_000L))),
                null, null, null, null);
        return new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PlayerNameResponse> getPlayer(PlayerNameRequest request) {
                return CompletableFuture.completedFuture(new PlayerNameResponse(null, target, 200));
            }

            @Override
            public CompletableFuture<PunishmentCreateResponse> createPunishmentWithResponse(PunishmentCreateRequest request) {
                requests.add(request);
                return CompletableFuture.completedFuture(new PunishmentCreateResponse(null, "PUN00001", 201));
            }
        };
    }

    private static Lamp<CommandActor> gatedLamp(StaffActionGate gate) {
        CommandAccessPolicy policy = new CommandAccessPolicy(gate);
        Lamp.Builder<CommandActor> builder = Lamp.builder();
        policy.install(builder);
        builder.parameterTypes(types -> types.addParameterType(PlayerName.class,
                (input, context) -> PlayerName.parse(input.readString())));
        return builder.build();
    }
}
