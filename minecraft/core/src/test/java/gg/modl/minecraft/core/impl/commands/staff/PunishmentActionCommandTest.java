package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.EnforcementCategory;
import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.response.PlayerProfileResponse;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.response.EvidenceUploadTokenResponse;
import gg.modl.minecraft.api.http.response.PunishmentDetailResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.impl.menus.MenuScreen;
import gg.modl.minecraft.core.impl.menus.util.ChatInputManager;
import gg.modl.minecraft.core.impl.menus.util.MenuSlots;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.TestAccounts;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.text.TextRun;
import gg.modl.minecraft.core.util.Java8Collections;
import gg.modl.minecraft.core.util.Permissions;
import org.junit.jupiter.api.Test;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishmentActionCommandTest {
    private static final String UPLOAD_LINK = "Upload \"evidence\" here";
    private static final String UPLOAD_LINK_HOVER = "Opens the upload page";

    @Test
    void encodesTheDynamicUploadTokenInTheClickableUploadLink() throws Exception {
        UUID senderUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174302");
        CompletableFuture<EvidenceUploadTokenResponse> tokenFuture = new CompletableFuture<>();
        String punishmentId = "punish\"\\id next";
        String token = "token\"\\line\nnext";
        FakePlatform platform = new FakePlatform()
                .register(new AbstractPlayer(senderUuid, "Staff", "203.0.113.20", true));
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        cache.cacheStaffPermissions(senderUuid, "Staff", "staff-1", "Moderator", null,
                Collections.singletonList(Permissions.PUNISHMENT_MODIFY_EVIDENCE));
        PluginServices services = TestPluginServices.install(cache, localeManager(),
                TestPluginServices.runningGate(cache, localeManager()), null);
        PunishmentActionCommand command = new PunishmentActionCommand(
                TestHttpClients.connected(httpClientReturning(tokenFuture, punishmentId)),
                platform,
                cache,
                localeManager(),
                PanelUrl.of("https://panel.example.com")
        );

        try {
            uploadThenResolve(command, senderUuid, tokenFuture, punishmentId, token);
        } finally {
            PluginServices.uninstall(services);
        }

        TextRun link = platform.lastText().runs().get(0);
        assertEquals(UPLOAD_LINK, link.text());
        assertEquals(TextClick.openUrl("https://panel.example.com/upload-evidence/" + URLEncoder.encode(token, StandardCharsets.UTF_8)),
                link.click());
        assertEquals(UPLOAD_LINK_HOVER, link.hover().plainText());
    }

    @Test
    void staffWithoutTheEvidencePermissionGetNoUploadLinkAndNoEvidencePrompt() {
        UUID senderUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174303");
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(senderUuid, "Helper", "203.0.113.21", true));
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        cache.cacheStaffPermissions(senderUuid, "Helper", "staff-2", "Helper", null,
                Collections.singletonList(Permissions.TICKET_VIEW_ALL));
        ChatInputManager chatInput = new ChatInputManager(platform, localeManager());
        PluginServices services = TestPluginServices.install(cache, localeManager(),
                TestPluginServices.runningGate(cache, localeManager()), chatInput);
        PunishmentActionCommand command = new PunishmentActionCommand(TestHttpClients.connected(new FakeModlHttpClient()),
                platform, cache, localeManager(), PanelUrl.of("https://panel.example.com"));
        try {
            FakeCommandActor actor = new FakeCommandActor(senderUuid, "Helper");
            command.punishmentAction(actor, "upload-evidence", "PUNISH01");
            command.punishmentAction(actor, "link-evidence", "PUNISH01");

            assertFalse(chatInput.handleChat(senderUuid, "https://evidence.example/clip"));
            assertTrue(platform.sentTexts().stream()
                    .allMatch(sent -> sent.text().equals(localeManager().text("general.no_permission"))));
        } finally {
            PluginServices.uninstall(services);
        }
    }

    @Test
    void aMalformedPunishmentIdIsRefusedBeforeAnyRequest() {
        UUID senderUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174304");
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(senderUuid, "Staff", "203.0.113.22", true));
        MapLocaleManager localeManager = localeManager().put("print.punishment_detail.not_found", "No punishment {id}");
        PunishmentActionCommand command = new PunishmentActionCommand(TestHttpClients.connected(new FakeModlHttpClient()),
                platform, new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())), localeManager, PanelUrl.of("https://panel.example.com"));
        FakeCommandActor actor = new FakeCommandActor(senderUuid, "Staff");

        command.punishmentAction(actor, "modify", "BAD\nID");
        command.punishmentAction(actor, "upload-evidence", "");

        assertEquals("No punishment BADID", actor.messages().get(0));
        assertEquals("No punishment ", actor.messages().get(1));
    }

    @Test
    void theModifyMenuOfANewMuteHasItsVoiceSwitch() {
        UUID senderUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174308");
        UUID targetUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174309");
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        cache.cacheSkinTexture(targetUuid, "texture");
        cache.cacheStaffPermissions(senderUuid, "Staff", "staff-1", "Moderator", null,
                Arrays.asList(Permissions.PUNISHMENT_VIEW, Permissions.PUNISHMENT_MODIFY, Permissions.PUNISHMENT_MODIFY_OPTIONS));
        LocaleManager locale = new LocaleManager();
        PluginServices services = TestPluginServices.install(cache, locale);
        PunishmentDetailResponse.PunishmentDetail mute = PunishmentDetailResponse.PunishmentDetail.builder()
                .id("MUTE0001").playerUuid(targetUuid.toString()).playerName("Target").issuerName("Staff").type("Chat Abuse")
                .typeOrdinal(6).issued(Instant.now()).started(Instant.now()).active(true).category(EnforcementCategory.MUTE)
                .channels(Collections.singletonList(MuteSlot.CHAT)).voiceChoice(false).build();
        FakeModlHttpClient httpClient = new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PunishmentDetailResponse> getPunishmentDetail(String punishmentId) {
                return CompletableFuture.completedFuture(new PunishmentDetailResponse(mute, 200));
            }

            @Override
            public CompletableFuture<PlayerProfileResponse> getPlayerProfile(UUID uuid) {
                return CompletableFuture.completedFuture(
                        new PlayerProfileResponse(TestAccounts.account(targetUuid, "Target"), 200, 1, 0));
            }
        };

        try (MenuScreen screen = MenuScreen.of(senderUuid)) {
            FakePlatform platform = new FakePlatform()
                    .register(new AbstractPlayer(senderUuid, "Staff", "203.0.113.24", true))
                    .registerWrapper(senderUuid, screen.viewer());
            new PunishmentActionCommand(TestHttpClients.connected(httpClient), platform, cache, locale,
                    PanelUrl.of("https://panel.example.com"))
                    .punishmentAction(new FakeCommandActor(senderUuid, "Staff"), "modify", "MUTE0001");

            assertEquals("toggleVoiceMute",
                    screen.menu().actionHandlerString(MenuSlots.MODIFY_FIRST_TYPE_OPTION).orElse(null));
        } finally {
            PluginServices.uninstall(services);
        }
    }

    @Test
    void modifyingAPunishmentTheServerDoesNotKnowNamesTheIdInsteadOfAnUnreachablePanel() {
        UUID senderUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174305");
        FakeCommandActor actor = new FakeCommandActor(senderUuid, "Staff");

        modifyAnswering(senderUuid, Java8Collections.failedFuture(
                new ApiClientException(404, "Punishment not found", "NOT_FOUND"))).punishmentAction(actor, "modify", "not-an-id");

        assertEquals(Collections.singletonList("No punishment not-an-id"), actor.messages());
    }

    @Test
    void modifyingWhileThePanelIsUnreachableSaysSo() {
        UUID senderUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174306");
        FakeCommandActor actor = new FakeCommandActor(senderUuid, "Staff");

        modifyAnswering(senderUuid, Java8Collections.failedFuture(
                new PanelUnavailableException("/minecraft/punishments/ZZZZZZZZ", 503, "down"))).punishmentAction(actor, "modify", "ZZZZZZZZ");

        assertEquals(Collections.singletonList("Panel unavailable"), actor.messages());
    }

    @Test
    void modifyingWhenTheServerRefusesForAnotherReasonNamesTheReason() {
        UUID senderUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174307");
        FakeCommandActor actor = new FakeCommandActor(senderUuid, "Staff");

        modifyAnswering(senderUuid, Java8Collections.failedFuture(
                new ApiClientException(400, "Bad punishment id", "INVALID_ARGUMENT"))).punishmentAction(actor, "modify", "ZZZZZZZZ");

        assertEquals(Collections.singletonList("Load failed: Bad punishment id"), actor.messages());
    }

    private static PunishmentActionCommand modifyAnswering(UUID senderUuid,
                                                           CompletableFuture<PunishmentDetailResponse> answer) {
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(senderUuid, "Staff", "203.0.113.23", true));
        MapLocaleManager localeManager = localeManager()
                .put("print.punishment_detail.not_found", "No punishment {id}")
                .put("print.punishment_detail.load_failed", "Load failed: {error}")
                .put("api_errors.panel_unavailable", "Panel unavailable");
        FakeModlHttpClient httpClient = new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PunishmentDetailResponse> getPunishmentDetail(String punishmentId) {
                return answer;
            }
        };
        return new PunishmentActionCommand(TestHttpClients.connected(httpClient), platform,
                new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())), localeManager, PanelUrl.of("https://panel.example.com"));
    }

    private static void uploadThenResolve(PunishmentActionCommand command, UUID senderUuid,
                                          CompletableFuture<EvidenceUploadTokenResponse> tokenFuture,
                                          String punishmentId, String token) {
        command.punishmentAction(new FakeCommandActor(senderUuid, "Staff"), "upload-evidence", punishmentId);
        tokenFuture.complete(new EvidenceUploadTokenResponse(token, 200));
    }

    private static MapLocaleManager localeManager() {
        return new MapLocaleManager()
                .put("punishment_action.generating_upload", "Generating upload link")
                .put("punishment_action.upload_failed", "Upload failed")
                .put("punishment_action.upload_link", UPLOAD_LINK)
                .put("punishment_action.upload_link_hover", UPLOAD_LINK_HOVER);
    }

    private static ModlHttpClient httpClientReturning(CompletableFuture<EvidenceUploadTokenResponse> tokenFuture,
                                                      String expectedPunishmentId) {
        return new FakeModlHttpClient() {
            @Override
            public CompletableFuture<EvidenceUploadTokenResponse> createEvidenceUploadToken(String punishmentId,
                                                                                            String issuerName,
                                                                                            ActionIssuer issuer) {
                assertEquals(expectedPunishmentId, punishmentId);
                assertEquals(ActionIssuer.staff("staff-1"), issuer);
                return tokenFuture;
            }
        };
    }

}
