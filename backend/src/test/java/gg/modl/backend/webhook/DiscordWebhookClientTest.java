package gg.modl.backend.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.GeneralSettings;
import gg.modl.backend.settings.service.GeneralSettingsService;
import gg.modl.backend.webhook.settings.WebhookSettings;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatusCode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class DiscordWebhookClientTest {
    private static final String OLD_PANEL_ICON = "/v1/storage/objects/modl_instance/icons_panel/old.png";
    private static final String NEW_PANEL_ICON = "/v1/storage/objects/modl_instance/icons_panel/new.png";

    private final RestClient restClient = mock(RestClient.class);
    private final PublicUrls publicUrls = mock(PublicUrls.class);
    private final GeneralSettingsService generalSettings = mock(GeneralSettingsService.class);
    private final InstanceContext instanceContext = mock(InstanceContext.class);
    private final WebhookDeliveryStatus status = new WebhookDeliveryStatus();
    private final DiscordWebhookClient client = clientOver(restClient);

    DiscordWebhookClientTest() {
        when(publicUrls.origin()).thenReturn("https://panel.example.com");
        when(instanceContext.instance()).thenReturn(mock(Server.class));
        panelIcon("");
    }

    @Test
    void anEmptyAvatarUsesThePanelIconCurrentAtSendTime() {
        panelIcon(OLD_PANEL_ICON);
        assertThat(client.payload(settings(""), List.of(), false))
            .containsEntry("avatar_url", "https://panel.example.com" + OLD_PANEL_ICON);

        panelIcon(NEW_PANEL_ICON);
        assertThat(client.payload(settings(""), List.of(), false))
            .containsEntry("avatar_url", "https://panel.example.com" + NEW_PANEL_ICON);

        panelIcon("");
        assertThat(client.payload(settings(""), List.of(), false)).doesNotContainKey("avatar_url");
    }

    @Test
    void aStoredCopyOfAnEarlierPanelIconFollowsTheCurrentIcon() {
        panelIcon(NEW_PANEL_ICON);
        assertThat(client.payload(settings(OLD_PANEL_ICON), List.of(), false))
            .containsEntry("avatar_url", "https://panel.example.com" + NEW_PANEL_ICON);

        panelIcon("");
        assertThat(client.payload(settings(OLD_PANEL_ICON), List.of(), false)).doesNotContainKey("avatar_url");
    }

    @Test
    void aChosenAvatarIsKeptWhateverThePanelIcon() {
        panelIcon(NEW_PANEL_ICON);

        assertThat(client.payload(settings("https://cdn.example.com/a.png"), List.of(), false))
            .containsEntry("avatar_url", "https://cdn.example.com/a.png");
    }

    @Test
    void anEmptyOrUnusableAvatarIsLeftOutAndARelativeOneIsMadeAbsolute() {
        assertThat(client.payload(settings(""), List.of(), false)).doesNotContainKey("avatar_url");
        assertThat(client.payload(settings("icon.png"), List.of(), false)).doesNotContainKey("avatar_url");
        assertThat(client.payload(settings("ftp://files.example/icon.png"), List.of(), false)).doesNotContainKey("avatar_url");
        assertThat(client.payload(settings("/v1/public/icons/panel.png"), List.of(), false))
            .containsEntry("avatar_url", "https://panel.example.com/v1/public/icons/panel.png");
        assertThat(client.payload(settings("https://cdn.example.com/a.png"), List.of(), false))
            .containsEntry("avatar_url", "https://cdn.example.com/a.png");
    }

    @Test
    void onlyTheConfiguredRoleCanBeMentioned() {
        WebhookSettings settings = settings("").toBuilder().discordAdminRoleId("42").build();

        Map<String, Object> mentioning = client.payload(settings, List.of(), true);
        Map<String, Object> quiet = client.payload(settings, List.of(), false);

        assertThat(mentioning).containsEntry("content", "<@&42>")
            .containsEntry("allowed_mentions", Map.of("parse", List.of(), "roles", List.of("42")));
        assertThat(quiet).doesNotContainKey("content")
            .containsEntry("allowed_mentions", Map.of("parse", List.of(), "roles", List.of()));
    }

    @Test
    void aBlankBotNameFallsBackToTheDefault() {
        assertThat(client.payload(settings("").toBuilder().botName(" ").build(), List.of(), false))
            .containsEntry("username", DiscordWebhookClient.DEFAULT_BOT_NAME);
    }

    @Test
    void aStoredUrlThatIsNoLongerAllowedIsRecordedAsAFailureWithoutAnyRequest() {
        Optional<WebhookFailureReason> failure = client.send(settings("").toBuilder().discordWebhookUrl("https://evil.example/hook").build(),
            WebhookEvent.NEW_TICKETS, List.of(), false);

        assertThat(failure).contains(WebhookFailureReason.INVALID_URL);
        assertThat(status.lastFailure()).contains(new WebhookDeliveryFailure(Instant.ofEpochMilli(1_000L),
            WebhookEvent.NEW_TICKETS, WebhookFailureReason.INVALID_URL, 0));
        verifyNoInteractions(restClient);
    }

    @ParameterizedTest
    @CsvSource({"429, RATE_LIMITED, true", "503, DISCORD_ERROR, true", "404, REJECTED, false"})
    void onlyAFailureOnDiscordsSideIsTemporary(int httpStatus, WebhookFailureReason reason, boolean temporary) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer.bindTo(builder).build()
            .expect(requestTo("https://discord.com/api/webhooks/1/token"))
            .andRespond(withStatus(HttpStatusCode.valueOf(httpStatus)));

        assertThat(clientOver(builder.build()).send(settings(""), WebhookEvent.NEW_TICKETS, List.of(), false)).contains(reason);
        assertThat(reason.temporary()).isEqualTo(temporary);
        assertThat(status.lastFailure()).map(WebhookDeliveryFailure::httpStatus).contains(httpStatus);
    }

    @Test
    void anAcceptedMessageHasNoFailure() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer.bindTo(builder).build()
            .expect(requestTo("https://discord.com/api/webhooks/1/token"))
            .andRespond(withNoContent());

        assertThat(clientOver(builder.build()).send(settings(""), WebhookEvent.NEW_TICKETS, List.of(), false)).isEmpty();
        assertThat(status.lastFailure()).isEmpty();
    }

    private DiscordWebhookClient clientOver(RestClient http) {
        return new DiscordWebhookClient(http, new WebhookAvatars(generalSettings, instanceContext, publicUrls), status,
            Clock.fixed(Instant.ofEpochMilli(1_000L), ZoneOffset.UTC));
    }

    private void panelIcon(String url) {
        when(generalSettings.getGeneralSettings(any())).thenReturn(GeneralSettings.builder().panelIconUrl(url).build());
    }

    private static WebhookSettings settings(String avatarUrl) {
        return WebhookSettings.builder()
            .discordWebhookUrl("https://discord.com/api/webhooks/1/token")
            .botName("Bot")
            .avatarUrl(avatarUrl)
            .discordAdminRoleId("")
            .build();
    }
}
