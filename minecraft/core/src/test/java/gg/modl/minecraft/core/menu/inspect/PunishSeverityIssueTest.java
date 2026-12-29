package gg.modl.minecraft.core.menu.inspect;

import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.model.CirrusClickType;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.service.MenuBuildService;
import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.http.request.PunishmentCreateRequest;
import gg.modl.minecraft.api.http.response.PunishmentCreateResponse;
import gg.modl.minecraft.api.http.response.PunishmentPreviewResponse;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.api.http.response.ReportsResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.chat.ChatInputManager;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.menu.base.MenuScreen;
import gg.modl.minecraft.core.menu.item.MenuSlots;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.staff.PermissionUtil;
import gg.modl.minecraft.core.staff.Permissions;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.TestAccounts;
import gg.modl.minecraft.core.support.TestPluginServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishSeverityIssueTest {
    private static final int ORDINAL = 12;
    private static final String APPLY = PermissionUtil.punishmentApplyPermission(ORDINAL);
    private static final List<String> LINKED = Collections.singletonList("REPORT-1");
    private static final List<String> LINKING = Collections.unmodifiableList(Arrays.asList(
            Permissions.TICKET_VIEW_ALL, Permissions.TICKET_CLOSE_ALL, Permissions.PUNISHMENT_MODIFY_TICKETS));

    private final UUID viewer = UUID.randomUUID();
    private final InspectContext target = new InspectContext(TestAccounts.account(UUID.randomUUID(), "Target"), 0, 0);
    private final FakePlatform platform = new FakePlatform();
    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final LocaleManager locale = new LocaleManager();
    private final List<PunishmentCreateRequest> created = new ArrayList<>();
    private int previewRequests, reportLookups;
    private PunishmentPreviewResponse.SeverityPreview preview;
    private final FakeModlHttpClient client = new FakeModlHttpClient() {
        @Override
        public CompletableFuture<PunishmentPreviewResponse> getPunishmentPreview(UUID playerUuid, int typeOrdinal) {
            previewRequests++;
            CompletableFuture<PunishmentPreviewResponse> answer = new CompletableFuture<>();
            if (preview == null) answer.completeExceptionally(new IllegalStateException("preview unavailable"));
            else answer.complete(PunishmentPreviewResponse.builder().status(200).regular(preview).build());
            return answer;
        }

        @Override
        protected CompletableFuture<ReportsResponse> playerReports() {
            reportLookups++;
            return CompletableFuture.completedFuture(new ReportsResponse(Collections.emptyList(), 200));
        }

        @Override
        public CompletableFuture<PunishmentCreateResponse> createPunishmentWithResponse(PunishmentCreateRequest request) {
            created.add(request);
            return CompletableFuture.completedFuture(new PunishmentCreateResponse(null, null, 201));
        }
    };
    private PluginServices services;

    @BeforeEach
    void install() {
        services = TestPluginServices.install(cache, locale, TestPluginServices.runningGate(cache, locale),
                new ChatInputManager(platform, locale));
        cache.cacheSkinTexture(target.account().getMinecraftUuid(), "texture");
    }

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void theLinkReportsItemNeedsToSeeCloseAndLinkReports() {
        for (String missing : LINKING) {
            grantExcept(missing);
            assertFalse(severityMenu(Collections.emptyList()).actionHandlerString(MenuSlots.SEVERITY_LINK_REPORTS).isPresent(), missing);
        }

        grantExcept(null);
        assertTrue(severityMenu(Collections.emptyList()).actionHandlerString(MenuSlots.SEVERITY_LINK_REPORTS).isPresent());
    }

    @Test
    void aLinkReportsClickWithoutOneOfThePermissionsOpensNothing() {
        grantExcept(null);
        PunishSeverityMenu menu = severityMenu(Collections.emptyList());
        menu.registerActionHandlers();

        for (String missing : LINKING) {
            grantExcept(missing);
            menu.actionHandler(MenuSlots.SEVERITY_LINK_REPORTS).orElseThrow(AssertionError::new).handle(click());
            assertEquals(locale.text("general.no_permission").legacyText(), platform.lastMessage(), missing);
        }

        assertEquals(0, reportLookups);
    }

    @Test
    void issuingWithLinkedReportsAfterAPermissionWasRevokedSendsNothing() {
        for (String revoked : Arrays.asList(Permissions.TICKET_CLOSE_ALL, Permissions.PUNISHMENT_MODIFY_TICKETS)) {
            grantExcept(null);
            PunishSeverityMenu menu = severityMenu(LINKED);
            menu.registerActionHandlers();
            menu.actionHandler(MenuSlots.SEVERITY_REGULAR).orElseThrow(AssertionError::new).handle(click());
            grantExcept(revoked);

            PluginServices.chatInput().handleChat(viewer, "spamming");

            assertTrue(created.isEmpty(), revoked);
        }
    }

    @Test
    void issuingWithLinkedReportsSendsThemWithThePunishmentAndNamesTheirNumber() {
        grantExcept(null);
        PunishSeverityMenu menu = severityMenu(LINKED);
        menu.registerActionHandlers();
        menu.actionHandler(MenuSlots.SEVERITY_REGULAR).orElseThrow(AssertionError::new).handle(click());

        PluginServices.chatInput().handleChat(viewer, "spamming");

        assertEquals(1, created.size());
        assertEquals(LINKED, created.get(0).getAttachedTicketIds());
        assertEquals(locale.text("menus.punish_severity.reports_resolved", mapOf("count", "1")).legacyText(), platform.lastMessage());
    }

    @Test
    void optionsChangedRightBeforeIssuingCount() {
        grant(APPLY);

        try (MenuScreen screen = MenuScreen.of(viewer)) {
            wipingMenu().display(screen.viewer());
            screen.click(MenuSlots.SEVERITY_SILENT);
            screen.click(MenuSlots.SEVERITY_STAT_WIPE);
            screen.click(MenuSlots.SEVERITY_REGULAR);
            PluginServices.chatInput().handleChat(viewer, "spamming");

            assertEquals(true, created.get(0).getData().get("silent"));
            assertEquals(true, created.get(0).getData().get(Punishment.DATA_KEY_WIPE_AFTER_EXPIRY));
            assertEquals(1, previewRequests);
            assertEquals(1, screen.openedMenus());
            assertEquals(2, screen.updates());
        }
    }

    @Test
    void theSilentToggleStartsAtTheDefaultOfTheNetworkAndIsSentAsShown() {
        grant(APPLY);

        assertEquals(silentToggleTitle(false), startingMenu(false).get(MenuSlots.SEVERITY_SILENT).displayName().asLegacyText());
        assertEquals(silentToggleTitle(true), startingMenu(true).get(MenuSlots.SEVERITY_SILENT).displayName().asLegacyText());
        assertEquals(false, issue(startingMenu(false)).getData().get("silent"));
        assertEquals(true, issue(startingMenu(true)).getData().get("silent"));

        try (MenuScreen screen = MenuScreen.of(viewer)) {
            created.clear();
            startingMenu(true).display(screen.viewer());
            screen.click(MenuSlots.SEVERITY_SILENT);
            screen.click(MenuSlots.SEVERITY_REGULAR);
            PluginServices.chatInput().handleChat(viewer, "spamming");

            assertEquals(false, created.get(0).getData().get("silent"));
        }
    }

    @Test
    void anOptionChangedWhileTheReasonIsAwaitedDoesNotChangeTheIssuedPunishment() {
        grant(APPLY);

        try (MenuScreen screen = MenuScreen.of(viewer)) {
            wipingMenu().display(screen.viewer());
            screen.click(MenuSlots.SEVERITY_REGULAR);
            screen.click(MenuSlots.SEVERITY_SILENT);
            PluginServices.chatInput().handleChat(viewer, "spamming");

            assertEquals(false, created.get(0).getData().get("silent"));
        }
    }

    @Test
    void comingBackFromTheReportListKeepsTheOptionsAndAsksForNoPreview() {
        grantExcept(null);

        try (MenuScreen screen = MenuScreen.of(viewer)) {
            PunishSeverityMenu menu = severityMenu(Collections.emptyList());
            menu.display(screen.viewer());
            screen.click(MenuSlots.SEVERITY_SILENT);
            screen.click(MenuSlots.SEVERITY_LINK_REPORTS);
            assertEquals(1, reportLookups);
            screen.click(MenuSlots.BACK_BUTTON);

            assertSame(menu, screen.menu());
            assertEquals(1, previewRequests);
            screen.click(MenuSlots.SEVERITY_REGULAR);
            PluginServices.chatInput().handleChat(viewer, "spamming");
            assertEquals(true, created.get(0).getData().get("silent"));
        }
    }

    @Test
    void thePreviewShowsTheLengthInTheServersWords() {
        grant(APPLY);
        MapLocaleManager words = words();

        assertEquals(Collections.singletonList("Length: 1d 2h"), lengthLines(words, previewOf(false, 93_600_000L, "Ban")));
        assertEquals(Collections.singletonList("Forever: permanent"), lengthLines(words, previewOf(true, 0L, "Ban")));
        assertEquals(Collections.<String>emptyList(), lengthLines(words, previewOf(false, 0L, "Kick")));
    }

    @Test
    void theVoiceToggleShowsOnlyForATypeWithAVoiceToggleDefaultAndStartsAtThatDefault() {
        grant(APPLY);

        assertFalse(severityMenu(null, null).actionHandlerString(MenuSlots.SEVERITY_VOICE_MUTE).isPresent());
        assertEquals(voiceToggleTitle(false), severityMenu(false, null).get(MenuSlots.SEVERITY_VOICE_MUTE).displayName().asLegacyText());
        assertEquals(voiceToggleTitle(true), severityMenu(true, null).get(MenuSlots.SEVERITY_VOICE_MUTE).displayName().asLegacyText());
        assertEquals(voiceToggleTitle(false), severityMenu(true, false).get(MenuSlots.SEVERITY_VOICE_MUTE).displayName().asLegacyText());
    }

    @Test
    void issuingLeavesTheVoiceChoiceToTheBackendUntilStaffChangedIt() {
        grant(APPLY);

        assertFalse(issue(severityMenu(true, null)).getData().containsKey(Punishment.DATA_KEY_VOICE_MUTE));
        assertEquals(false, issue(severityMenu(true, false)).getData().get(Punishment.DATA_KEY_VOICE_MUTE));
        assertEquals(true, issue(severityMenu(false, true)).getData().get(Punishment.DATA_KEY_VOICE_MUTE));
        assertFalse(issue(severityMenu(null, true)).getData().containsKey(Punishment.DATA_KEY_VOICE_MUTE));
    }

    private PunishmentCreateRequest issue(PunishSeverityMenu menu) {
        created.clear();
        menu.registerActionHandlers();
        menu.actionHandler(MenuSlots.SEVERITY_REGULAR).orElseThrow(AssertionError::new).handle(click());
        PluginServices.chatInput().handleChat(viewer, "spamming");
        assertEquals(1, created.size());
        return created.get(0);
    }

    private String voiceToggleTitle(boolean enabled) {
        return toggleTitle("voice_mute", enabled);
    }

    private String silentToggleTitle(boolean enabled) {
        return toggleTitle("silent_mode", enabled);
    }

    private String toggleTitle(String toggleKey, boolean enabled) {
        return locale.text("menus.punish_severity." + toggleKey,
                mapOf("state", locale.text(enabled ? "menus.common.enabled" : "menus.common.disabled"))).legacyText();
    }

    private PunishSeverityMenu severityMenu(List<String> linkedReportIds) {
        return severityMenu(linkedReportIds, null, null);
    }

    private PunishSeverityMenu severityMenu(@Nullable Boolean voiceToggleDefault, @Nullable Boolean voiceMute) {
        return severityMenu(Collections.emptyList(), voiceToggleDefault, voiceMute);
    }

    private PunishSeverityMenu severityMenu(List<String> linkedReportIds, @Nullable Boolean voiceToggleDefault,
                                            @Nullable Boolean voiceMute) {
        PunishmentTypesResponse.PunishmentTypeData type = new PunishmentTypesResponse.PunishmentTypeData(
                "Spam", "Social", "", "", null, null, null, null, null, null, null, null, ORDINAL, ORDINAL, true,
                voiceToggleDefault, false);
        return new PunishSeverityMenu(platform, client, viewer, "Staff", target, type, null, null,
                new PunishSeverityMenu.PunishmentOptions(false, false, false, new ArrayList<>(linkedReportIds), voiceMute));
    }

    private PunishSeverityMenu wipingMenu() {
        return startingMenu(false);
    }

    private PunishSeverityMenu startingMenu(boolean silentToggleDefault) {
        PunishmentTypesResponse.PunishmentTypeData type = new PunishmentTypesResponse.PunishmentTypeData(
                "Spam", "Social", "", "", null, null, null, null, true, null, null, null, ORDINAL, ORDINAL, true, null,
                silentToggleDefault);
        return new PunishSeverityMenu(platform, client, viewer, "Staff", target, type, null, null);
    }

    private static PunishmentPreviewResponse.SeverityPreview previewOf(boolean permanent, long durationMs, String kind) {
        return PunishmentPreviewResponse.SeverityPreview.builder().permanent(permanent).durationMs(durationMs)
                .durationFormatted("English").punishmentType(kind).build();
    }

    private static MapLocaleManager words() {
        return new MapLocaleManager()
                .put("menus.punish_severity.preview_duration", "Length: {duration}")
                .put("menus.punish_severity.preview_duration_permanent", "Forever: {duration}")
                .put("general.permanent", "permanent")
                .put("config.duration_format.days", "{days}d")
                .put("config.duration_format.hours", "{hours}h")
                .withFallback(path -> path.substring(path.lastIndexOf('.') + 1));
    }

    private List<String> lengthLines(MapLocaleManager words, PunishmentPreviewResponse.SeverityPreview shown) {
        PluginServices.uninstall(services);
        services = TestPluginServices.install(cache, words);
        preview = shown;
        return severityMenu(null, null).get(MenuSlots.SEVERITY_REGULAR).lore().stream()
                .map(CirrusChatElement::asLegacyText)
                .filter(line -> line.startsWith("Length") || line.startsWith("Forever"))
                .collect(Collectors.toList());
    }

    private void grantExcept(@Nullable String missing) {
        List<String> permissions = new ArrayList<>(LINKING);
        permissions.add(APPLY);
        permissions.add(Permissions.PUNISHMENT_VIEW);
        permissions.remove(missing);
        grant(permissions.toArray(new String[0]));
    }

    private void grant(String... permissions) {
        cache.cacheStaffPermissions(viewer, "Staff", "staff-1", "Helper", null, Arrays.asList(permissions));
    }

    private static Click click() {
        MenuBuildService closingService = (MenuBuildService) Proxy.newProxyInstance(MenuBuildService.class.getClassLoader(),
                new Class<?>[]{MenuBuildService.class}, (proxy, method, arguments) -> null);
        return new Click(CirrusClickType.LEFT_CLICK,
                new DisplayedMenu(null, null, null, closingService, 1L, new AtomicBoolean()), null, 0);
    }
}
