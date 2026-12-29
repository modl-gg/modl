package gg.modl.minecraft.core.menu.punishment;

import gg.modl.minecraft.api.MuteSlot;
import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.model.CirrusClickType;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.service.MenuBuildService;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.request.AddPunishmentNoteRequest;
import gg.modl.minecraft.api.http.request.ChangePunishmentDurationRequest;
import gg.modl.minecraft.api.http.request.ModifyPunishmentTicketsRequest;
import gg.modl.minecraft.api.http.request.PardonPunishmentRequest;
import gg.modl.minecraft.api.http.request.TogglePunishmentOptionRequest;
import gg.modl.minecraft.api.http.response.PardonResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.chat.ChatInputManager;
import gg.modl.minecraft.core.http.ApiFailures;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.staff.Permissions;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import gg.modl.minecraft.core.support.TestPluginServices;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishmentModificationActionsTest {
    private static final String MUTE_ID = "MUTE0001";
    private static final String OTHER_ID = "OTHER001";
    private static final long ONE_HOUR = 3_600_000L;

    private final UUID staff = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();
    private final FakePlatform platform = new FakePlatform();
    private final CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
    private final Cache cache = new Cache(registry);
    private final CachedProfile profile = registry.createProfile(target, PlayerConnection.of(new Object()));
    private final RecordingClient client = new RecordingClient();
    private PluginServices services;

    @BeforeEach
    void installServices() {
        LocaleManager locale = new LocaleManager();
        services = TestPluginServices.install(cache, locale, TestPluginServices.runningGate(cache, locale),
                new ChatInputManager(platform, locale));
        profile.mutes().apply(new SimplePunishment("MUTE", "MUTE", null, "Spam", MUTE_ID, null, null, null, true, 1, false, true, false));
    }

    @AfterEach
    void uninstallServices() {
        PluginServices.uninstall(services);
    }

    @Test
    void pardoningTheCachedMuteReleasesIt() {
        grant(Permissions.PUNISHMENT_MODIFY, Permissions.PUNISHMENT_MODIFY_PARDON);

        actions(MUTE_ID).handlePardon(click());

        assertFalse(profile.mutes().isChatMuted());
    }

    @Test
    void pardoningAnotherPunishmentKeepsTheMute() {
        grant(Permissions.PUNISHMENT_MODIFY, Permissions.PUNISHMENT_MODIFY_PARDON);

        actions(OTHER_ID).handlePardon(click());

        assertTrue(profile.mutes().isChatMuted());
    }

    @Test
    void aChangedDurationReachesTheMuteOnlyThroughThePushOfTheAcceptedChange() {
        grant(Permissions.PUNISHMENT_MODIFY, Permissions.PUNISHMENT_MODIFY_DURATION, Permissions.PUNISHMENT_MODIFY_PARDON);

        changeDuration(MUTE_ID);

        assertEquals(1, client.durationChanges.size());
        assertTrue(profile.mutes().isChatMuted());
        assertTrue(profile.mutes().held(MuteSlot.CHAT).isPermanent());
    }

    @Test
    void staffWithoutThePardonPermissionCannotPardonFromAnyMenu() {
        grant(Permissions.TICKET_VIEW_ALL, Permissions.PUNISHMENT_MODIFY_DURATION);

        actions(MUTE_ID).handlePardon(click());

        assertTrue(client.pardons.isEmpty());
        assertTrue(profile.mutes().isChatMuted());
    }

    @Test
    void aSubPermissionAllowsOnlyItsOwnAction() {
        grant(Permissions.PUNISHMENT_MODIFY_PARDON);
        PunishmentModificationActions actions = actions(MUTE_ID);

        actions.handleToggleStatWipe(click());
        actions.handleToggleAltBlock(click());
        actions.handleAddNote(click());
        actions.handlePardon(click());

        assertTrue(client.toggles.isEmpty());
        assertEquals(1, client.pardons.size());
    }

    @Test
    void theVoiceToggleFlipsTheStaffVoiceChoiceOfTheMute() {
        grant(Permissions.PUNISHMENT_MODIFY_OPTIONS);
        Punishment voiceMuted = Punishment.builder().id(MUTE_ID)
                .channels(Collections.singletonList(MuteSlot.CHAT)).voiceChoice(true).build();

        actionsFor(voiceMuted, new ArrayList<>()).handleToggleVoiceMute(click());
        actions(MUTE_ID).handleToggleVoiceMute(click());

        assertEquals(2, client.toggles.size());
        assertEquals("VOICE", client.toggles.get(0).getOption());
        assertFalse(client.toggles.get(0).isEnabled());
        assertTrue(client.toggles.get(1).isEnabled());
    }

    @Test
    void theVoiceToggleNeedsTheOptionsPermission() {
        grant(Permissions.PUNISHMENT_MODIFY_PARDON);

        actions(MUTE_ID).handleToggleVoiceMute(click());

        assertTrue(client.toggles.isEmpty());
    }

    @Test
    void aDurationTypedAfterTheStaffMemberWasDemotedIsNotApplied() {
        grant(Permissions.PUNISHMENT_MODIFY_DURATION);
        actions(MUTE_ID).handleChangeDuration(click());

        cache.retainStaff(Collections.<UUID>emptySet());
        PluginServices.chatInput().handleChat(staff, "1h");

        assertTrue(client.durationChanges.isEmpty());
        assertTrue(profile.mutes().held(MuteSlot.CHAT).isPermanent());
    }

    @Test
    void aNoteTypedAfterTheStaffMemberWasDemotedIsNotAdded() {
        grant(Permissions.PUNISHMENT_MODIFY_NOTE);
        actions(MUTE_ID).handleAddNote(click());

        cache.retainStaff(Collections.<UUID>emptySet());
        PluginServices.chatInput().handleChat(staff, "note text");

        assertTrue(client.notes.isEmpty());
    }

    @Test
    void linkedTicketsChosenAfterTheStaffMemberWasDemotedAreNotSaved() {
        grant(Permissions.PUNISHMENT_MODIFY_TICKETS);
        PunishmentModificationActions actions = actions(MUTE_ID);

        cache.retainStaff(Collections.<UUID>emptySet());
        actions.saveLinkedTickets(click(), Collections.singleton("TICKET01"), player -> { });

        assertTrue(client.ticketChanges.isEmpty());
    }

    @Test
    void linkedTicketsAreSavedWithThePermission() {
        grant(Permissions.PUNISHMENT_MODIFY_TICKETS);

        actions(MUTE_ID).saveLinkedTickets(click(), Collections.singleton("TICKET01"), player -> { });

        assertEquals(1, client.ticketChanges.size());
        assertEquals(Collections.singletonList("TICKET01"), client.ticketChanges.get(0).getAddTicketIds());
    }

    @Test
    void anOptionChangeTheBackendRefusesShowsTheLocalizedPermissionMessage() {
        grant(Permissions.PUNISHMENT_MODIFY_OPTIONS);
        List<String> messages = new ArrayList<>();
        FakeModlHttpClient refusing = new FakeModlHttpClient() {
            @Override
            public CompletableFuture<Void> togglePunishmentOption(TogglePunishmentOptionRequest request) {
                CompletableFuture<Void> refused = new CompletableFuture<>();
                refused.completeExceptionally(new ApiClientException(403, "You do not have permission to make this change"));
                return refused;
            }
        };

        new PunishmentModificationActions(platform, refusing, staff, "Staff", target,
                Punishment.builder().id(MUTE_ID).build(), text -> messages.add(text.legacyText()), refreshed -> { }, player -> { })
                .handleToggleStatWipe(click());

        assertEquals(Collections.singletonList(PluginServices.locale().text("general.no_permission").legacyText()), messages);
    }

    @Test
    void theDurationPermissionAloneCannotShortenAndSaysWhy() {
        grant(Permissions.PUNISHMENT_MODIFY_DURATION);
        List<String> messages = new ArrayList<>();

        actionsFor(Punishment.builder().id(MUTE_ID).typeOrdinal(1).started(Instant.now()).build(), messages).handleChangeDuration(click());
        PluginServices.chatInput().handleChat(staff, "1h");

        assertTrue(client.durationChanges.isEmpty());
        assertTrue(messages.contains(PluginServices.locale().text(ApiFailures.SHORTENING_NEEDS_PARDON_KEY).legacyText()));
    }

    @Test
    void theDurationPermissionAloneMayLengthen() {
        grant(Permissions.PUNISHMENT_MODIFY_DURATION);
        Punishment oneHour = Punishment.builder().id(MUTE_ID).typeOrdinal(1).started(Instant.now())
                .dataMap(Collections.singletonMap("duration", (Object) ONE_HOUR)).build();

        actionsFor(oneHour, new ArrayList<>()).handleChangeDuration(click());
        PluginServices.chatInput().handleChat(staff, "2h");

        assertEquals(1, client.durationChanges.size());
    }

    @Test
    void aMonthTypedInTheMenuFollowsTheCommandGrammar() {
        grant(Permissions.PUNISHMENT_MODIFY_DURATION);
        Punishment oneHour = Punishment.builder().id(MUTE_ID).typeOrdinal(1).started(Instant.now())
                .dataMap(Collections.singletonMap("duration", (Object) ONE_HOUR)).build();

        actionsFor(oneHour, new ArrayList<>()).handleChangeDuration(click());
        PluginServices.chatInput().handleChat(staff, "1mo");

        assertEquals(1, client.durationChanges.size());
        assertEquals(Long.valueOf(30L * 24 * ONE_HOUR), client.durationChanges.get(0).getNewDuration());
    }

    @Test
    void thePermanentKeywordMayHaveSpacesAroundIt() {
        grant(Permissions.PUNISHMENT_MODIFY_DURATION);
        Punishment oneHour = Punishment.builder().id(MUTE_ID).typeOrdinal(1).started(Instant.now())
                .dataMap(Collections.singletonMap("duration", (Object) ONE_HOUR)).build();

        actionsFor(oneHour, new ArrayList<>()).handleChangeDuration(click());
        PluginServices.chatInput().handleChat(staff, " perm ");

        assertEquals(1, client.durationChanges.size());
        assertNull(client.durationChanges.get(0).getNewDuration());
    }

    @Test
    void anUnreadableDurationIsRefusedWithoutARequest() {
        grant(Permissions.PUNISHMENT_MODIFY_DURATION, Permissions.PUNISHMENT_MODIFY_PARDON);
        List<String> messages = new ArrayList<>();

        actionsFor(Punishment.builder().id(MUTE_ID).typeOrdinal(1).started(Instant.now()).build(), messages)
                .handleChangeDuration(click());
        PluginServices.chatInput().handleChat(staff, "99999999999999999999d");

        assertTrue(client.durationChanges.isEmpty());
        assertTrue(messages.contains(PluginServices.locale().text("menus.modify_punishment.duration.invalid").legacyText()));
    }

    @Test
    void durationAndPardonTogetherMayShorten() {
        grant(Permissions.PUNISHMENT_MODIFY_DURATION, Permissions.PUNISHMENT_MODIFY_PARDON);

        actionsFor(Punishment.builder().id(MUTE_ID).typeOrdinal(1).started(Instant.now()).build(), new ArrayList<>()).handleChangeDuration(click());
        PluginServices.chatInput().handleChat(staff, "1h");

        assertEquals(1, client.durationChanges.size());
    }

    @Test
    void aRefusedOptionToggleShowsTheBackendReason() {
        grant(Permissions.PUNISHMENT_MODIFY_OPTIONS);
        List<String> messages = new ArrayList<>();
        FakeModlHttpClient refusing = new FakeModlHttpClient() {
            @Override
            public CompletableFuture<Void> togglePunishmentOption(TogglePunishmentOptionRequest request) {
                CompletableFuture<Void> refused = new CompletableFuture<>();
                refused.completeExceptionally(new ApiClientException(403, "refused", ApiFailures.SHORTENING_NEEDS_PARDON));
                return refused;
            }
        };

        new PunishmentModificationActions(platform, refusing, staff, "Staff", target,
                Punishment.builder().id(MUTE_ID).build(), text -> messages.add(text.legacyText()), refreshed -> { }, player -> { })
                .handleToggleAltBlock(click());

        assertEquals(Collections.singletonList(PluginServices.locale().text(ApiFailures.SHORTENING_NEEDS_PARDON_KEY).legacyText()),
                messages);
    }

    private PunishmentModificationActions actionsFor(Punishment punishment, List<String> messages) {
        return new PunishmentModificationActions(platform, client, staff, "Staff", target,
                punishment, text -> messages.add(text.legacyText()), refreshed -> { }, player -> { });
    }

    private void grant(String... permissions) {
        cache.cacheStaffPermissions(staff, "Staff", "staff-1", "Helper", null, Arrays.asList(permissions));
    }

    private void changeDuration(String punishmentId) {
        actions(punishmentId).handleChangeDuration(click());
        PluginServices.chatInput().handleChat(staff, "1h");
    }

    private PunishmentModificationActions actions(String punishmentId) {
        return new PunishmentModificationActions(platform, client, staff, "Staff", target,
                Punishment.builder().id(punishmentId).build(), message -> { }, refreshed -> { }, player -> { });
    }

    private static Click click() {
        MenuBuildService closingService = (MenuBuildService) Proxy.newProxyInstance(MenuBuildService.class.getClassLoader(),
                new Class<?>[]{MenuBuildService.class}, (proxy, method, arguments) -> null);
        return new Click(CirrusClickType.LEFT_CLICK,
                new DisplayedMenu(null, null, null, closingService, 1L, new AtomicBoolean()), null, 0);
    }

    private static final class RecordingClient extends FakeModlHttpClient {
        private final List<PardonPunishmentRequest> pardons = new ArrayList<>();
        private final List<ChangePunishmentDurationRequest> durationChanges = new ArrayList<>();
        private final List<TogglePunishmentOptionRequest> toggles = new ArrayList<>();
        private final List<AddPunishmentNoteRequest> notes = new ArrayList<>();
        private final List<ModifyPunishmentTicketsRequest> ticketChanges = new ArrayList<>();

        @Override
        public CompletableFuture<PardonResponse> pardonPunishment(PardonPunishmentRequest request) {
            pardons.add(request);
            return CompletableFuture.completedFuture(new PardonResponse(null, 200, 1, true));
        }

        @Override
        public CompletableFuture<Void> changePunishmentDuration(ChangePunishmentDurationRequest request) {
            durationChanges.add(request);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> togglePunishmentOption(TogglePunishmentOptionRequest request) {
            toggles.add(request);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> addPunishmentNote(AddPunishmentNoteRequest request) {
            notes.add(request);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> modifyPunishmentTickets(ModifyPunishmentTicketsRequest request) {
            ticketChanges.add(request);
            return CompletableFuture.completedFuture(null);
        }
    }
}
