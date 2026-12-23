package gg.modl.minecraft.core.impl.menus.inspect;

import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.model.CirrusClickType;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.service.MenuBuildService;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.request.PunishmentCreateRequest;
import gg.modl.minecraft.api.http.response.PunishmentCreateResponse;
import gg.modl.minecraft.api.http.response.PunishmentPreviewResponse;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.api.http.response.ReportsResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.impl.menus.util.ChatInputManager;
import gg.modl.minecraft.core.impl.menus.util.InspectContext;
import gg.modl.minecraft.core.impl.menus.util.MenuSlots;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.staff.PermissionUtil;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestAccounts;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.util.Permissions;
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

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishSeverityIssueTest {
    private static final int ORDINAL = 12;
    private static final String APPLY = PermissionUtil.punishmentApplyPermission(ORDINAL);
    private static final List<String> LINKED = Collections.singletonList("REPORT-1");

    private final UUID viewer = UUID.randomUUID();
    private final InspectContext target = new InspectContext(TestAccounts.account(UUID.randomUUID(), "Target"), 0, 0);
    private final FakePlatform platform = new FakePlatform();
    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final LocaleManager locale = new LocaleManager();
    private final List<PunishmentCreateRequest> created = new ArrayList<>();
    private final List<String> resolved = new ArrayList<>();
    private final List<UUID> reportLookups = new ArrayList<>();
    private final FakeModlHttpClient client = new FakeModlHttpClient() {
        @Override
        public CompletableFuture<PunishmentPreviewResponse> getPunishmentPreview(UUID playerUuid, int typeOrdinal) {
            CompletableFuture<PunishmentPreviewResponse> unavailable = new CompletableFuture<>();
            unavailable.completeExceptionally(new IllegalStateException("preview unavailable"));
            return unavailable;
        }

        @Override
        public CompletableFuture<ReportsResponse> getPlayerReports(UUID playerUuid, String status) {
            reportLookups.add(playerUuid);
            return new CompletableFuture<>();
        }

        @Override
        public CompletableFuture<PunishmentCreateResponse> createPunishmentWithResponse(PunishmentCreateRequest request) {
            created.add(request);
            return CompletableFuture.completedFuture(new PunishmentCreateResponse(null, null, 201));
        }

        @Override
        public CompletableFuture<Void> resolveReport(String reportId, String resolvedBy, String resolution,
                                                     String punishmentId, ActionIssuer issuer) {
            resolved.add(reportId);
            return CompletableFuture.completedFuture(null);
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
    void theLinkReportsItemNeedsTheCloseReportsPermission() {
        grant(APPLY, Permissions.TICKET_VIEW_ALL);
        assertFalse(severityMenu(Collections.emptyList()).actionHandlerString(MenuSlots.SEVERITY_LINK_REPORTS).isPresent());

        grant(APPLY, Permissions.TICKET_VIEW_ALL, Permissions.TICKET_CLOSE_ALL);
        assertTrue(severityMenu(Collections.emptyList()).actionHandlerString(MenuSlots.SEVERITY_LINK_REPORTS).isPresent());
    }

    @Test
    void aLinkReportsClickWithoutTheCloseReportsPermissionOpensNothing() {
        grant(APPLY, Permissions.TICKET_VIEW_ALL, Permissions.TICKET_CLOSE_ALL);
        PunishSeverityMenu menu = severityMenu(Collections.emptyList());
        menu.registerActionHandlers();
        grant(APPLY, Permissions.TICKET_VIEW_ALL);

        menu.actionHandler(MenuSlots.SEVERITY_LINK_REPORTS).orElseThrow(AssertionError::new).handle(click());

        assertTrue(reportLookups.isEmpty());
        assertEquals(locale.text("general.no_permission").legacyText(), platform.lastMessage());
    }

    @Test
    void issuingWithLinkedReportsAfterTheCloseReportsPermissionWasRevokedSendsNothing() {
        grant(APPLY, Permissions.TICKET_VIEW_ALL, Permissions.TICKET_CLOSE_ALL);
        PunishSeverityMenu menu = severityMenu(LINKED);
        menu.registerActionHandlers();
        menu.actionHandler(MenuSlots.SEVERITY_REGULAR).orElseThrow(AssertionError::new).handle(click());
        grant(APPLY, Permissions.TICKET_VIEW_ALL);

        PluginServices.chatInput().handleChat(viewer, "spamming");

        assertTrue(created.isEmpty());
        assertTrue(resolved.isEmpty());
    }

    @Test
    void issuingWithLinkedReportsResolvesThemWhileThePermissionIsHeld() {
        grant(APPLY, Permissions.TICKET_VIEW_ALL, Permissions.TICKET_CLOSE_ALL);
        PunishSeverityMenu menu = severityMenu(LINKED);
        menu.registerActionHandlers();
        menu.actionHandler(MenuSlots.SEVERITY_REGULAR).orElseThrow(AssertionError::new).handle(click());

        PluginServices.chatInput().handleChat(viewer, "spamming");

        assertEquals(1, created.size());
        assertEquals(LINKED, created.get(0).getAttachedTicketIds());
        assertEquals(LINKED, resolved);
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
        return locale.text("menus.punish_severity.voice_mute",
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
                voiceToggleDefault);
        return new PunishSeverityMenu(platform, client, viewer, "Staff", target, type, null, null,
                new PunishSeverityMenu.PunishmentOptions(false, false, false, new ArrayList<>(linkedReportIds), voiceMute));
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
