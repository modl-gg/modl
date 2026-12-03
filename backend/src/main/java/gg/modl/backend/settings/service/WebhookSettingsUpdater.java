package gg.modl.backend.settings.service;

import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.WebhookSettings;
import gg.modl.backend.settings.data.WebhookSettingsChange;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class WebhookSettingsUpdater {
    private static final FieldChanges<WebhookSettings> CHANGES =
        FieldChanges.<WebhookSettings>summarizedAs("Changed webhook settings: ")
            .compare("webhooks", WebhookSettings::isEnabled)
            .compare("notifications", WebhookSettings::getNotifications)
            .compare("bot name", WebhookSettings::getBotName)
            .compare("avatar URL", WebhookSettings::getAvatarUrl)
            .compare("admin role", WebhookSettings::getDiscordAdminRoleId)
            .compare("embed templates", WebhookSettings::getEmbedTemplates)
            .build();

    private final WebhookSettingsService settings;
    private final PanelActionAuditor auditor;

    public VersionedSettings<WebhookSettings> updateWebhookSettings(Server server, @Nullable String actorEmail, long expectedVersion,
                                                                    WebhookSettingsChange change) {
        return settings.updateWebhookSettings(server, expectedVersion, change, write -> summary(write.before(), write.after().data())
            .ifPresent(summary -> auditor.recordStaffAction(server, actorEmail, summary))).after();
    }

    static Optional<String> summary(WebhookSettings before, WebhookSettings after) {
        List<String> changed = new ArrayList<>(CHANGES.between(before, after));
        urlChange(before.getDiscordWebhookUrl(), after.getDiscordWebhookUrl()).ifPresent(changed::add);
        return CHANGES.summarize(changed);
    }

    private static Optional<String> urlChange(@Nullable String previous, @Nullable String next) {
        String stored = blankToNull(previous);
        String saved = blankToNull(next);
        if (Objects.equals(stored, saved)) {
            return Optional.empty();
        }
        if (saved == null) {
            return Optional.of("webhook URL removed");
        }
        return Optional.of(stored == null ? "webhook URL added" : "webhook URL replaced");
    }

    private static @Nullable String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
