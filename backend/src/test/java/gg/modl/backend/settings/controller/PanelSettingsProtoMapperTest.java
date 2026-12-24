package gg.modl.backend.settings.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.DurationDetail;
import gg.modl.backend.settings.data.GeneralSettings;
import gg.modl.backend.settings.data.OffenseLevelDurations;
import gg.modl.backend.settings.data.PunishmentDurations;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.data.TicketFormSettings;
import gg.modl.backend.settings.data.VoiceScope;
import gg.modl.backend.settings.data.WebhookSettings;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.settings.service.VoiceReportReadiness;
import gg.modl.backend.webhook.WebhookDeliveryFailure;
import gg.modl.backend.webhook.WebhookEvent;
import gg.modl.backend.webhook.WebhookFailureReason;
import gg.modl.proto.modl.v1.AIPunishmentConfigRequest;
import gg.modl.proto.modl.v1.AIPunishmentConfigsUpdate;
import gg.modl.proto.modl.v1.AppealForm;
import gg.modl.proto.modl.v1.AppealFormField;
import gg.modl.proto.modl.v1.AppealFormSection;
import gg.modl.proto.modl.v1.PunishmentTypeRequest;
import gg.modl.proto.modl.v1.UpdateAIModerationSettingsRequest;
import gg.modl.proto.modl.v1.UpdateWebhookSettingsRequest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PanelSettingsProtoMapperTest {

    @Test
    void appealFormOptionsMappingsAndHiddenSectionsSurviveBothDirections() {
        AppealForm form = AppealForm.newBuilder()
            .addFields(AppealFormField.newBuilder()
                .setId("kind")
                .setType("dropdown")
                .addOptions("Mistake")
                .addOptions("Other")
                .putOptionSectionMapping("Other", "details"))
            .addSections(AppealFormSection.newBuilder().setId("details").setHideByDefault(true))
            .build();

        PunishmentType stored = PanelSettingsProtoMapper.fromPunishmentTypeRequest(
            PunishmentTypeRequest.newBuilder().setName("Griefing").setAppealForm(form).build());

        assertThat(stored.getAppealForm().getFields().getFirst().getOptions()).containsExactly("Mistake", "Other");
        assertThat(stored.getAppealForm().getFields().getFirst().getOptionSectionMapping()).containsEntry("Other", "details");
        assertThat(stored.getAppealForm().getSections().getFirst().isHideByDefault()).isTrue();
        assertThat(PanelSettingsProtoMapper.toPunishmentType(stored).getAppealForm()).isEqualTo(form);
    }

    @Test
    void aPunishmentTypeRequestTellsAFieldLeftOutFromAnEmptyOne() {
        PunishmentType leftOut = PanelSettingsProtoMapper.fromPunishmentTypeRequest(PunishmentTypeRequest.getDefaultInstance());
        PunishmentType emptied = PanelSettingsProtoMapper.fromPunishmentTypeRequest(PunishmentTypeRequest.newBuilder()
            .setStaffDescription("").setPlayerDescription("").setCanBeAltBlocking(false).build());

        assertThat(leftOut).isEqualTo(new PunishmentType());
        assertThat(emptied.getStaffDescription()).isEmpty();
        assertThat(emptied.getPlayerDescription()).isEmpty();
        assertThat(emptied.getCanBeAltBlocking()).isFalse();
        assertThat(emptied.getName()).isNull();
    }

    @Test
    @SuppressWarnings("deprecation")
    void thePublicSettingsCarryTheTicketFormsTypedAndInTheLegacyStruct() {
        TicketFormSettings forms = TicketFormSettings.builder()
            .bug(TicketFormSettings.TicketForm.builder().requireEmail(true)
                .fields(List.of(TicketFormSettings.FormField.builder().id("steps").type("textarea").label("Steps").build()))
                .build())
            .build();
        GeneralSettings general = GeneralSettings.builder().serverDisplayName("Block Party").defaultLanguage("de").build();

        gg.modl.proto.modl.v1.PublicSettingsResponse response = PanelSettingsProtoMapper.toPublicSettingsResponse(
            general, forms, Map.of("bug", Map.of("requireEmail", true)), true).build();

        assertThat(response.getTicketFormSettings()).isEqualTo(PanelSettingsProtoMapper.toTicketFormSettings(forms));
        assertThat(response.getTicketFormSettings().getBug().getFields(0).getId()).isEqualTo("steps");
        assertThat(response.getTicketFormSettings().hasSupport()).isFalse();
        assertThat(response.getTicketForms().getFieldsOrThrow("bug").getStructValue().getFieldsOrThrow("requireEmail")
            .getBoolValue()).isTrue();
        assertThat(response.getServerExists()).isTrue();
        assertThat(response.getServerDisplayName()).isEqualTo("Block Party");
        assertThat(response.getEmailDelivery()).isTrue();
    }

    @Test
    void thePunishmentTypeResponseTellsThePanelWhichTypesTakeAiSuggestions() {
        PunishmentType configured = PunishmentType.builder().name("Griefing").category("Gameplay").ordinal(30)
            .durations(new PunishmentDurations(banDurations(), banDurations(), banDurations())).build();
        PunishmentType kickNamedCategory = PunishmentType.builder().name("Warn Kick").category("Kick").ordinal(32).build();
        PunishmentType manualBan = PunishmentType.builder().name("Manual Ban").category("Administrative").ordinal(2).build();
        PunishmentType identityRestricted = PunishmentType.builder().name("Skin Rule").category("Social").ordinal(31)
            .permanentUntilSkinChange(true).build();

        assertThat(PanelSettingsProtoMapper.toPunishmentType(configured).getAcceptsAiSuggestions()).isTrue();
        assertThat(PanelSettingsProtoMapper.toPunishmentType(kickNamedCategory).getAcceptsAiSuggestions()).isFalse();
        assertThat(PanelSettingsProtoMapper.toPunishmentType(manualBan).getAcceptsAiSuggestions()).isFalse();
        assertThat(PanelSettingsProtoMapper.toPunishmentType(identityRestricted).getAcceptsAiSuggestions()).isFalse();
        assertThat(PanelSettingsProtoMapper.toPunishmentType(manualBan).hasAcceptsAiSuggestions()).isTrue();
    }

    @Test
    void thePunishmentTypeResponseCarriesTheVoiceToggleDefaultOnlyForTypesThatOfferTheToggle() {
        PunishmentType manualMute = PunishmentType.builder().name("Manual Mute").category("Administrative").ordinal(1).build();
        PunishmentType chatOnly = manualMute.toBuilder().voiceScope(VoiceScope.CHAT).build();
        PunishmentType voiceOnly = manualMute.toBuilder().voiceScope(VoiceScope.VOICE).build();
        PunishmentType manualBan = PunishmentType.builder().name("Manual Ban").category("Administrative").ordinal(2)
            .voiceScope(VoiceScope.CHAT).build();

        assertThat(PanelSettingsProtoMapper.toPunishmentType(manualMute).getVoiceToggleDefault()).isTrue();
        assertThat(PanelSettingsProtoMapper.toPunishmentType(chatOnly).hasVoiceToggleDefault()).isTrue();
        assertThat(PanelSettingsProtoMapper.toPunishmentType(chatOnly).getVoiceToggleDefault()).isFalse();
        assertThat(PanelSettingsProtoMapper.toPunishmentType(voiceOnly).hasVoiceToggleDefault()).isFalse();
        assertThat(PanelSettingsProtoMapper.toPunishmentType(manualBan).hasVoiceToggleDefault()).isFalse();
    }

    private static OffenseLevelDurations banDurations() {
        return new OffenseLevelDurations(
            new DurationDetail(1, "days", "ban"),
            new DurationDetail(3, "days", "ban"),
            new DurationDetail(7, "days", "ban"));
    }

    @Test
    void webhookAndAiModerationResponsesCarryTheirVersion() {
        VoiceReportReadiness readiness = mock(VoiceReportReadiness.class);
        when(readiness.acknowledgements()).thenReturn(new ProcessingAcknowledgements(List.of()));
        assertThat(PanelSettingsProtoMapper.toWebhookSettings(
            new VersionedSettings<>(WebhookSettings.builder().build(), 7, null), Optional.empty()).getVersion()).isEqualTo(7);
        assertThat(PanelSettingsProtoMapper.toAIModerationSettings(
            new VersionedSettings<>(AIModerationSettings.builder().build(), 9, null), readiness).getVersion())
            .isEqualTo(9);
    }

    @Test
    void theWebhookResponseNeverCarriesTheSecretUrl() {
        gg.modl.proto.modl.v1.WebhookSettings response = PanelSettingsProtoMapper.toWebhookSettings(new VersionedSettings<>(
            WebhookSettings.builder().discordWebhookUrl("https://discord.com/api/webhooks/1/secret-token-abcd").build(), 1, null),
            Optional.empty());

        assertThat(response.getDiscordWebhookConfigured()).isTrue();
        assertThat(response.getDiscordWebhookUrlSuffix()).isEqualTo("abcd");
        assertThat(response.toString()).doesNotContain("secret-token");
        assertThat(PanelSettingsProtoMapper.toWebhookSettings(new VersionedSettings<>(WebhookSettings.builder().build(), 1, null),
            Optional.empty()).getDiscordWebhookConfigured()).isFalse();
    }

    @Test
    void theLastDeliveryFailureIsShownWithoutTheWebhookUrl() {
        gg.modl.proto.modl.v1.WebhookSettings response = PanelSettingsProtoMapper.toWebhookSettings(new VersionedSettings<>(
            WebhookSettings.builder().discordWebhookUrl("https://discord.com/api/webhooks/1/secret-token-abcd").build(), 1, null),
            Optional.of(new WebhookDeliveryFailure(Instant.ofEpochMilli(1_700_000_000_000L), WebhookEvent.AUDIT_LOGS,
                WebhookFailureReason.REJECTED, 400)));

        assertThat(response.getLastDeliveryFailure().getFailedAt()).isEqualTo(1_700_000_000_000L);
        assertThat(response.getLastDeliveryFailure().getEvent()).isEqualTo("auditLogs");
        assertThat(response.getLastDeliveryFailure().getReason()).isEqualTo("REJECTED");
        assertThat(response.getLastDeliveryFailure().getHttpStatus()).isEqualTo(400);
        assertThat(response.toString()).doesNotContain("secret-token");
    }

    @Test
    void anUpdateWithoutAWebhookUrlKeepsTheStoredOne() {
        assertThat(PanelSettingsProtoMapper.fromUpdateWebhookSettingsRequest(
            UpdateWebhookSettingsRequest.newBuilder().setBotName("bot").build()).replacementWebhookUrl()).isNull();
        assertThat(PanelSettingsProtoMapper.fromUpdateWebhookSettingsRequest(
            UpdateWebhookSettingsRequest.newBuilder().setDiscordWebhookUrl("").build()).replacementWebhookUrl()).isEmpty();
    }

    @Test
    @SuppressWarnings("deprecation")
    void anAiModerationUpdateReplacesTheConfigsOnlyWhenTheyAreSent() {
        AIPunishmentConfigRequest config = AIPunishmentConfigRequest.newBuilder().setId("6").setName("Chat Abuse")
            .setAiDescription("insults").setEnabled(true).build();

        assertThat(PanelSettingsProtoMapper.fromUpdateAIModerationSettingsRequest(
            UpdateAIModerationSettingsRequest.newBuilder().setEnableAiReview(true).build()).aiPunishmentConfigs()).isNull();
        assertThat(PanelSettingsProtoMapper.fromUpdateAIModerationSettingsRequest(
            UpdateAIModerationSettingsRequest.newBuilder().setAiPunishmentConfigsUpdate(AIPunishmentConfigsUpdate.getDefaultInstance())
                .build()).aiPunishmentConfigs()).isEmpty();
        assertThat(PanelSettingsProtoMapper.fromUpdateAIModerationSettingsRequest(
            UpdateAIModerationSettingsRequest.newBuilder().setAiPunishmentConfigsUpdate(
                AIPunishmentConfigsUpdate.newBuilder().putConfigs("6", config)).build()).aiPunishmentConfigs()).containsOnlyKeys("6");
        assertThat(PanelSettingsProtoMapper.fromUpdateAIModerationSettingsRequest(
            UpdateAIModerationSettingsRequest.newBuilder().putAiPunishmentConfigs("6", config).build()).aiPunishmentConfigs())
            .containsOnlyKeys("6");
    }
}
