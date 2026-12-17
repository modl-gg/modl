package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.Staff2faTokenResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.service.Staff2faService;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.RunColor;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.text.TextRun;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VerifyCommandTest {
    @Test
    void sendsVerifyLinkAndRepliesOnPlatformMainThread() {
        UUID senderUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174200");
        CompletableFuture<Staff2faTokenResponse> tokenFuture = new CompletableFuture<>();
        FakePlatform platform = platform(new AbstractPlayer(senderUuid, "ModlStaff", "203.0.113.10", true));
        MapLocaleManager localeManager = localeManager();
        TestStaff2faService staff2faService = new TestStaff2faService(true, false);
        HttpClientHolder httpClientHolder = TestHttpClients.connected(httpClientReturning(tokenFuture));
        VerifyCommand command = new VerifyCommand(platform, localeManager, staff2faService, httpClientHolder);
        FakeCommandActor actor = new FakeCommandActor(senderUuid, "ModlStaff");

        command.verify(actor);

        Staff2faTokenResponse response = new Staff2faTokenResponse(null, "https://panel.example.com/verify/token-123");
        tokenFuture.complete(response);

        assertEquals(Collections.emptyList(), actor.messages());
        assertNull(platform.lastText());

        platform.runScheduledTasks();

        assertEquals(Arrays.asList(
                "Verify your identity",
                "Open this link to continue",
                "Complete verification in your browser"
        ), actor.messages());
        assertEquals(senderUuid, platform.lastTextUuid());
        TextRun link = onlyRun(platform.lastText());
        assertEquals("Click here", link.text());
        assertEquals(RunColor.of(NamedColor.GREEN), link.style().color());
        assertTrue(link.style().has(Decoration.BOLD));
        assertEquals(TextClick.openUrl("https://panel.example.com/verify/token-123"), link.click());
        assertEquals("Open the verification page", link.hover().plainText());
    }

    @Test
    void keepsAVerifyLinkThatNeedsEscapingIntact() {
        UUID senderUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174201");
        CompletableFuture<Staff2faTokenResponse> tokenFuture = new CompletableFuture<>();
        FakePlatform platform = platform(new AbstractPlayer(senderUuid, "ModlStaff", "203.0.113.11", true));
        MapLocaleManager localeManager = localeManager();
        localeManager.put("verify.click_here", "Click \"here\"\\now");
        TestStaff2faService staff2faService = new TestStaff2faService(true, false);
        HttpClientHolder httpClientHolder = TestHttpClients.connected(httpClientReturning(tokenFuture, senderUuid, "203.0.113.11"));
        VerifyCommand command = new VerifyCommand(platform, localeManager, staff2faService, httpClientHolder);
        FakeCommandActor actor = new FakeCommandActor(senderUuid, "ModlStaff");

        command.verify(actor);

        Staff2faTokenResponse response = new Staff2faTokenResponse(null, "https://panel.example.com/verify/token\"\\line\nnext");
        tokenFuture.complete(response);
        platform.runScheduledTasks();

        TextRun link = onlyRun(platform.lastText());
        assertEquals("Click \"here\"\\now", link.text());
        assertEquals(TextClick.openUrl("https://panel.example.com/verify/token\"\\line\nnext"), link.click());
        assertEquals("Open the verification page", link.hover().plainText());
    }

    @Test
    void aPlayerWithoutAnAddressGetsNoLinkAndNoRequestIsSent() {
        UUID senderUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174202");
        FakePlatform platform = platform(new AbstractPlayer(senderUuid, "ModlStaff", null, true));
        MapLocaleManager localeManager = localeManager().put("verify.no_address", "No address");
        TestStaff2faService staff2faService = new TestStaff2faService(true, false);
        HttpClientHolder httpClientHolder = TestHttpClients.connected(new FakeModlHttpClient());
        VerifyCommand command = new VerifyCommand(platform, localeManager, staff2faService, httpClientHolder);
        FakeCommandActor actor = new FakeCommandActor(senderUuid, "ModlStaff");

        command.verify(actor);
        platform.runScheduledTasks();

        assertEquals(Collections.singletonList("No address"), actor.messages());
        assertNull(platform.lastText());
    }

    private static TextRun onlyRun(ChatText text) {
        assertEquals(1, text.runs().size(), text.toString());
        return text.runs().get(0);
    }

    private static FakePlatform platform(AbstractPlayer player) {
        return new FakePlatform().register(player).autoRunMainThread(false);
    }

    private static MapLocaleManager localeManager() {
        return new MapLocaleManager()
                .put("verify.header", "Verify your identity")
                .put("verify.instructions", "Open this link to continue")
                .put("verify.click_here", "Click here")
                .put("verify.click_here_hover", "Open the verification page")
                .put("verify.footer", "Complete verification in your browser");
    }

    private static ModlHttpClient httpClientReturning(CompletableFuture<Staff2faTokenResponse> tokenFuture) {
        return httpClientReturning(tokenFuture, UUID.fromString("123e4567-e89b-12d3-a456-426614174200"), "203.0.113.10");
    }

    private static ModlHttpClient httpClientReturning(CompletableFuture<Staff2faTokenResponse> tokenFuture,
                                                      UUID expectedUuid,
                                                      String expectedIpAddress) {
        return new FakeModlHttpClient() {
            @Override
            public CompletableFuture<Staff2faTokenResponse> generateStaff2faToken(String minecraftUuid, String ip) {
                assertEquals(expectedUuid.toString(), minecraftUuid);
                assertEquals(expectedIpAddress, ip);
                return tokenFuture;
            }
        };
    }

    private static class TestStaff2faService extends Staff2faService {
        private final boolean enabled;
        private final boolean authenticated;

        private TestStaff2faService(boolean enabled, boolean authenticated) {
            super(null, null);
            this.enabled = enabled;
            this.authenticated = authenticated;
        }

        @Override
        public boolean isEnabled() {
            return enabled;
        }

        @Override
        public boolean isAuthenticated(UUID uuid) {
            return authenticated;
        }
    }
}
