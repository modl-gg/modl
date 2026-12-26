package gg.modl.minecraft.core.impl.commands.staff.punishments;

import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.request.CreatePlayerNoteRequest;
import gg.modl.minecraft.api.http.request.PlayerNameRequest;
import gg.modl.minecraft.api.http.request.PunishmentCreateRequest;
import gg.modl.minecraft.api.http.response.PlayerNameResponse;
import gg.modl.minecraft.api.http.response.PunishmentCreateResponse;
import gg.modl.minecraft.core.CommandAccessPolicy;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.network.ModerationSessionService;
import gg.modl.minecraft.core.player.PlayerLookupService;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.punishment.PunishmentTypeCacheManager;
import gg.modl.minecraft.core.staff.StaffAudiences;
import gg.modl.minecraft.core.staff.action.StaffActionGate;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.util.Java8Collections;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.Lamp;
import revxrsal.commands.command.CommandActor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

final class PunishmentCommandFixture {
    static final UUID TARGET = UUID.fromString("123e4567-e89b-12d3-a456-426614174777");
    static final String STAFF_NAME = "PanelName", STAFF_ID = "staff-7";

    final FakePlatform platform = new FakePlatform();
    final MapLocaleManager locale = new MapLocaleManager()
            .put("general.no_permission", "No permission")
            .put("general.invalid_syntax", "Invalid syntax")
            .put("general.punishment_issued", "Issued {type} on {target}")
            .put("general.punishment_issued_duration", "Issued {type} on {target}, {duration}")
            .put("punishment_words.duration_permanent", "permanent")
            .put("config.duration_format.days", "{days} days")
            .put("menus.punishment_kind.kick", "kick")
            .put("menus.punishment_kind.ban", "ban");
    final PunishmentTypeCacheManager types = new PunishmentTypeCacheManager();
    final List<PunishmentCreateRequest> punishments = new ArrayList<>();
    final List<CreatePlayerNoteRequest> notes = new ArrayList<>();
    @Nullable ApiClientException refusal;

    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final StaffActionGate gate = TestPluginServices.runningGate(cache, locale);
    private final Lamp<CommandActor> lamp = gatedLamp(gate);

    PunishmentCommandFixture(String targetName) {
        this(Collections.singletonList(new Account.Username(targetName, Instant.ofEpochMilli(1_000L))));
    }

    PunishmentCommandFixture(List<Account.Username> targetUsernames) {
        HttpClientHolder httpClient = TestHttpClients.connected(
                answering(new Account("id", TARGET, targetUsernames, null, null, null, null)));
        PlayerTargets targets = new PlayerTargets(
                new PlayerLookupService(platform, httpClient, Runnable::run, false), platform, locale,
                new ModerationSessionService());
        lamp.register(
                new BanCommand(httpClient, platform, cache, locale, targets),
                new MuteCommand(httpClient, platform, cache, locale, targets),
                new BlacklistCommand(httpClient, platform, cache, locale, targets),
                new KickCommand(httpClient, platform, cache, locale, targets),
                new PunishCommand(httpClient, platform, cache, locale, targets, gate, types),
                new WarnCommand(httpClient, platform, cache, locale, new StaffAudiences(uuid -> true, cache), targets));
    }

    FakeCommandActor fromConsole(String command) {
        return dispatch(FakeCommandActor.console(), command);
    }

    FakeCommandActor fromStaff(String command, String... permissions) {
        UUID staff = UUID.fromString("123e4567-e89b-12d3-a456-426614174778");
        cache.cacheStaffPermissions(staff, STAFF_NAME, STAFF_ID, "Helper", null, Arrays.asList(permissions));
        return dispatch(new FakeCommandActor(staff, "InGameName"), command);
    }

    PunishmentCreateRequest onlyPunishment() {
        if (punishments.size() != 1) throw new AssertionError("expected one punishment but got " + punishments);
        return punishments.get(0);
    }

    private FakeCommandActor dispatch(FakeCommandActor actor, String command) {
        lamp.dispatch(actor, command);
        return actor;
    }

    private FakeModlHttpClient answering(Account target) {
        return new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PlayerNameResponse> getPlayer(PlayerNameRequest request) {
                return CompletableFuture.completedFuture(new PlayerNameResponse(null, target, 200));
            }

            @Override
            public CompletableFuture<PunishmentCreateResponse> createPunishmentWithResponse(PunishmentCreateRequest request) {
                punishments.add(request);
                return refusal != null ? Java8Collections.failedFuture(refusal)
                        : CompletableFuture.completedFuture(new PunishmentCreateResponse(null, null, 201));
            }

            @Override
            public CompletableFuture<Void> createPlayerNote(CreatePlayerNoteRequest request) {
                notes.add(request);
                return CompletableFuture.completedFuture(null);
            }
        };
    }

    private static Lamp<CommandActor> gatedLamp(StaffActionGate gate) {
        Lamp.Builder<CommandActor> builder = Lamp.builder();
        new CommandAccessPolicy(gate).install(builder);
        builder.parameterTypes(types -> types.addParameterType(PlayerName.class,
                (input, context) -> PlayerName.parse(input.readString())));
        return builder.build();
    }
}
