package gg.modl.backend.settings.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.ai.settings.AIModerationSettings;
import gg.modl.backend.ai.settings.VoiceReportReadiness;
import gg.modl.backend.punishment.type.DurationDetail;
import gg.modl.backend.punishment.type.OffenseLevelDurations;
import gg.modl.backend.punishment.type.PunishmentDurations;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.VoiceScope;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import gg.modl.backend.settings.data.GeneralSettings;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.ticket.settings.TicketFormSettings;
import gg.modl.backend.webhook.WebhookDeliveryFailure;
import gg.modl.backend.webhook.WebhookEvent;
import gg.modl.backend.webhook.WebhookFailureReason;
import gg.modl.backend.webhook.settings.WebhookSettings;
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
        assertThat(toProto(stored).getAppealForm()).isEqualTo(form);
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
    void thePublicSettingsCarryTheTicketForms() {
        TicketFormSettings forms = TicketFormSettings.builder()
            .bug(TicketFormSettings.TicketForm.builder().requireEmail(true)
                .fields(List.of(TicketFormSettings.FormField.builder().id("steps").type("textarea").label("Steps").build()))
                .build())
            .build();
        GeneralSettings general = GeneralSettings.builder().serverDisplayName("Block Party").defaultLanguage("de").build();

        gg.modl.proto.modl.v1.PublicSettingsResponse response = PanelSettingsProtoMapper.toPublicSettingsResponse(
            general, forms, true).build();

        assertThat(response.getTicketFormSettings()).isEqualTo(PanelSettingsProtoMapper.toTicketFormSettings(forms));
        assertThat(response.getTicketFormSettings().getBug().getFields(0).getId()).isEqualTo("steps");
        assertThat(response.getTicketFormSettings().hasSupport()).isFalse();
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

        assertThat(toProto(configured).getAcceptsAiSuggestions()).isTrue();
        assertThat(toProto(kickNamedCategory).getAcceptsAiSuggestions()).isFalse();
        assertThat(toProto(manualBan).getAcceptsAiSuggestions()).isFalse();
        assertThat(toProto(identityRestricted).getAcceptsAiSuggestions()).isFalse();
        assertThat(toProto(manualBan).hasAcceptsAiSuggestions()).isTrue();
    }

    @Test
    void thePunishmentTypeResponseCarriesTheVoiceToggleDefaultOnlyForTypesThatOfferTheToggle() {
        PunishmentType manualMute = PunishmentType.builder().name("Manual Mute").category("Administrative").ordinal(1).build();
        PunishmentType chatOnly = manualMute.toBuilder().voiceScope(VoiceScope.CHAT).build();
        PunishmentType voiceOnly = manualMute.toBuilder().voiceScope(VoiceScope.VOICE).build();
        PunishmentType manualBan = PunishmentType.builder().name("Manual Ban").category("Administrative").ordinal(2)
            .voiceScope(VoiceScope.CHAT).build();

        assertThat(toProto(manualMute).getVoiceToggleDefault()).isTrue();
        assertThat(toProto(chatOnly).hasVoiceToggleDefault()).isTrue();
        assertThat(toProto(chatOnly).getVoiceToggleDefault()).isFalse();
        assertThat(toProto(voiceOnly).hasVoiceToggleDefault()).isFalse();
        assertThat(toProto(manualBan).hasVoiceToggleDefault()).isFalse();
    }

    @Test
    void thePunishmentTypeResponseTellsTheOwnSettingOfATypeFromHowItsPunishmentsStart() {
        PunishmentType manualBan = PunishmentType.builder().name("Manual Ban").category("Administrative").ordinal(2).build();

        gg.modl.proto.modl.v1.PunishmentType onASilentNetwork = PanelSettingsProtoMapper.toPunishmentType(manualBan, true);

        assertThat(onASilentNetwork.hasSilentByDefault()).isTrue();
        assertThat(onASilentNetwork.getSilentByDefault()).isFalse();
        assertThat(onASilentNetwork.getSilentToggleDefault()).isTrue();
        assertThat(toProto(manualBan).hasSilentToggleDefault()).isTrue();
        assertThat(toProto(manualBan).getSilentToggleDefault()).isFalse();
    }

    @Test
    void aPunishmentTypeRequestCarriesTheSilentDefaultOnlyWhenItWasSent() {
        for (boolean silent : new boolean[] {true, false}) {
            assertThat(PanelSettingsProtoMapper.fromPunishmentTypeRequest(
                PunishmentTypeRequest.newBuilder().setSilentByDefault(silent).build()).getSilentByDefault()).isEqualTo(silent);
        }
        assertThat(PanelSettingsProtoMapper.fromPunishmentTypeRequest(PunishmentTypeRequest.getDefaultInstance())
            .getSilentByDefault()).isNull();
    }

    private static gg.modl.proto.modl.v1.PunishmentType toProto(PunishmentType type) {
        return PanelSettingsProtoMapper.toPunishmentType(type, false);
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
    }
}
