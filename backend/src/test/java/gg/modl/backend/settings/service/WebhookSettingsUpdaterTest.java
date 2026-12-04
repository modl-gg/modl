package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.settings.data.WebhookSettings;
import gg.modl.backend.settings.data.WebhookSettingsChange;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.webhook.DiscordWebhookDelivery;
import gg.modl.backend.webhook.WebhookDeliveryStatus;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class WebhookSettingsUpdaterTest {
    private static final String ACTOR = "admin@example.com";
    private static final String FIRST_URL = "https://discord.com/api/webhooks/1/first-secret-token";
    private static final String SECOND_URL = "https://discord.com/api/webhooks/2/second-secret-token";

    private final PanelActionAuditor auditor = mock(PanelActionAuditor.class);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void replacingTheUrlIsAuditedWithoutTheUrl(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            WebhookSettingsUpdater updater = updater(kit);
            long version = updater.updateWebhookSettings(kit.server(), ACTOR, 0,
                new WebhookSettingsChange(WebhookSettings.builder().botName("bot").build(), FIRST_URL)).version();
            assertThat(lastSummary()).contains("webhook URL added").doesNotContain("secret-token", "discord.com");
            clearInvocations(auditor);

            updater.updateWebhookSettings(kit.server(), ACTOR, version,
                new WebhookSettingsChange(WebhookSettings.builder().botName("renamed").build(), SECOND_URL));

            assertThat(lastSummary()).isEqualTo("Changed webhook settings: bot name, webhook URL replaced");
        }
    }

    @SqlContractTest
    void clearingTheUrlIsAuditedAsRemoved(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            WebhookSettingsUpdater updater = updater(kit);
            long version = updater.updateWebhookSettings(kit.server(), ACTOR, 0,
                new WebhookSettingsChange(WebhookSettings.builder().botName("bot").build(), FIRST_URL)).version();
            clearInvocations(auditor);

            updater.updateWebhookSettings(kit.server(), ACTOR, version,
                new WebhookSettingsChange(WebhookSettings.builder().botName("bot").build(), ""));

            assertThat(lastSummary()).isEqualTo("Changed webhook settings: webhook URL removed");
        }
    }

    @SqlContractTest
    void anUnchangedSaveRecordsNothing(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            WebhookSettingsUpdater updater = updater(kit);
            long version = updater.updateWebhookSettings(kit.server(), ACTOR, 0,
                new WebhookSettingsChange(WebhookSettings.builder().botName("bot").build(), FIRST_URL)).version();
            clearInvocations(auditor);

            updater.updateWebhookSettings(kit.server(), ACTOR, version,
                new WebhookSettingsChange(WebhookSettings.builder().botName("bot").build(), null));

            verify(auditor, never()).recordStaffAction(any(), any(), any());
        }
    }

    private WebhookSettingsUpdater updater(InstanceTestKit kit) {
        WebhookSettingsService settings = new WebhookSettingsService(kit.documents(), mock(DiscordWebhookDelivery.class),
            new WebhookDeliveryStatus());
        return new WebhookSettingsUpdater(settings, auditor);
    }

    private String lastSummary() {
        ArgumentCaptor<String> summary = ArgumentCaptor.forClass(String.class);
        verify(auditor, atLeastOnce()).recordStaffAction(any(), eq(ACTOR), summary.capture());
        return summary.getValue();
    }
}
