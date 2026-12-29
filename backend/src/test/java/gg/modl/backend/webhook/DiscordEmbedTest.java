package gg.modl.backend.webhook;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.webhook.settings.WebhookSettings;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DiscordEmbedTest {
    @Test
    void aColorOutsideWhatDiscordAcceptsFallsBackToTheDefault() {
        assertThat(colorOf("-1")).isEqualTo(DiscordEmbed.DEFAULT_COLOR);
        assertThat(colorOf("#1000000")).isEqualTo(DiscordEmbed.DEFAULT_COLOR);
        assertThat(colorOf("#FF0000")).isEqualTo(0xFF0000);
        assertThat(colorOf("000000")).isZero();
        assertThat(colorOf("")).isEqualTo(DiscordEmbed.DEFAULT_COLOR);
    }

    @Test
    void placeholdersInsideSubstitutedValuesAreNeverExpandedAgain() {
        WebhookSettings.EmbedTemplate template = template("{{title}}", "{{unknown}} {{priority}}");

        DiscordEmbed embed = DiscordEmbed.fromTemplate(template,
            Map.of("title", "{{ticketUrl}} {{priority}}", "priority", "High", "ticketUrl", "https://panel.example.com"),
            Set.of(), DiscordEmbedLimits.TOTAL);

        assertThat(embed.content().title()).isEqualTo("{{ticketUrl}} {{priority}}");
        assertThat(embed.content().description()).isEqualTo("{{unknown}} High");
    }

    @Test
    void valuesWithReplacementCharactersAreInsertedAsWritten() {
        DiscordEmbed embed = DiscordEmbed.fromTemplate(template("{{reason}}", ""),
            Map.of("reason", "cost $5 \\ refund"), Set.of(), DiscordEmbedLimits.TOTAL);

        assertThat(embed.content().title()).isEqualTo("cost $5 \\ refund");
    }

    private static int colorOf(String color) {
        WebhookSettings.EmbedTemplate template = template("Event", "");
        template.setColor(color);
        return DiscordEmbed.fromTemplate(template, Map.of(), Set.of(), DiscordEmbedLimits.TOTAL).color();
    }

    private static WebhookSettings.EmbedTemplate template(String title, String description) {
        return WebhookSettings.EmbedTemplate.builder()
            .title(title).description(description).color("#ffffff").fields(List.of())
            .build();
    }
}
