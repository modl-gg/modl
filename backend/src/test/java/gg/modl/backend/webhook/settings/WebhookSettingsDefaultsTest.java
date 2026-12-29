package gg.modl.backend.webhook.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsDocumentService.RawSettingsState;
import gg.modl.backend.webhook.DiscordWebhookDelivery;
import gg.modl.backend.webhook.WebhookDeliveryStatus;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WebhookSettingsDefaultsTest {
    private final SettingsDocumentService documents = mock(SettingsDocumentService.class);
    private final WebhookSettingsService service =
        new WebhookSettingsService(documents, mock(DiscordWebhookDelivery.class), new WebhookDeliveryStatus());

    @Test
    void aStoredDocumentWithoutTemplatesReadsTheDefaultTemplates() {
        stored(Map.of("enabled", true));

        WebhookSettings.EmbedTemplates templates = service.getWebhookSettings(mock(Server.class)).getEmbedTemplates();

        assertThat(templates).isNotNull();
        assertThat(templates.getNewTickets()).extracting(WebhookSettings.EmbedTemplate::getTitle).isEqualTo("New Ticket Created");
        assertThat(templates.getNewPunishments()).extracting(WebhookSettings.EmbedTemplate::getTitle).isEqualTo("New Punishment Issued");
        assertThat(templates.getAuditLogs()).extracting(WebhookSettings.EmbedTemplate::getTitle).isEqualTo("Audit Log Entry");
    }

    @Test
    void aStoredTemplateIsKeptAndOnlyMissingOnesAreFilledIn() {
        Map<String, Object> custom = Map.of("title", "Custom", "description", "d", "color", "#000000", "fields", List.of());
        stored(Map.of("enabled", true, "embedTemplates", Map.of("newTickets", custom)));

        WebhookSettings.EmbedTemplates templates = service.getWebhookSettings(mock(Server.class)).getEmbedTemplates();

        assertThat(templates).isNotNull();
        assertThat(templates.getNewTickets()).extracting(WebhookSettings.EmbedTemplate::getTitle).isEqualTo("Custom");
        assertThat(templates.getAuditLogs()).extracting(WebhookSettings.EmbedTemplate::getTitle).isEqualTo("Audit Log Entry");
    }

    @Test
    void storedEmbedColorsAreReadInTheFormASaveAccepts() {
        Map<String, Object> shorthand = Map.of("title", "t", "description", "d", "color", "#fff", "fields", List.of());
        Map<String, Object> bare = Map.of("title", "t", "description", "d", "color", "E74C3C", "fields", List.of());
        Map<String, Object> named = Map.of("title", "t", "description", "d", "color", "red", "fields", List.of());
        stored(Map.of("enabled", true, "embedTemplates", Map.of("newTickets", shorthand, "newPunishments", bare, "auditLogs", named)));

        WebhookSettings.EmbedTemplates templates = service.getWebhookSettings(mock(Server.class)).getEmbedTemplates();

        assertThat(templates).isNotNull();
        assertThat(templates.getNewTickets()).extracting(WebhookSettings.EmbedTemplate::getColor).isEqualTo("");
        assertThat(templates.getNewPunishments()).extracting(WebhookSettings.EmbedTemplate::getColor).isEqualTo("#e74c3c");
        assertThat(templates.getAuditLogs()).extracting(WebhookSettings.EmbedTemplate::getColor).isEqualTo("");
    }

    @Test
    void aStoredCopyOfAPanelIconUploadReadsAsNoChosenAvatar() {
        stored(Map.of("enabled", true, "avatarUrl", "/v1/storage/objects/modl_instance/icons_panel/62ba92fa.png"));

        assertThat(service.getWebhookSettings(mock(Server.class)).getAvatarUrl()).isEmpty();
    }

    @Test
    void aChosenAvatarIsReadAsStored() {
        stored(Map.of("enabled", true, "avatarUrl", "https://cdn.example.com/a.png"));

        assertThat(service.getWebhookSettings(mock(Server.class)).getAvatarUrl()).isEqualTo("https://cdn.example.com/a.png");
    }

    private void stored(Map<String, Object> data) {
        when(documents.getRawState(SettingsType.WEBHOOKS.id())).thenReturn(new RawSettingsState(data, 3, null, true));
    }
}
