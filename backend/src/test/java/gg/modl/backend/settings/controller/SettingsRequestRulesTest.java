package gg.modl.backend.settings.controller;

import static org.assertj.core.api.Assertions.assertThat;

import build.buf.protovalidate.Validator;
import build.buf.protovalidate.ValidatorFactory;
import build.buf.protovalidate.exceptions.ValidationException;
import com.google.protobuf.Message;
import gg.modl.proto.modl.v1.CategoryThresholds;
import gg.modl.proto.modl.v1.OffenderThresholdSettings;
import gg.modl.proto.modl.v1.PatchPunishmentDefaultSettingsRequest;
import gg.modl.proto.modl.v1.PatchReplayRetentionSettingsRequest;
import gg.modl.proto.modl.v1.PatchStatusThresholdSettingsRequest;
import gg.modl.proto.modl.v1.PatchTicketFormSettingsRequest;
import gg.modl.proto.modl.v1.PunishmentDefaultSettings;
import gg.modl.proto.modl.v1.PunishmentTypeRequest;
import gg.modl.proto.modl.v1.TicketFormSettings;
import org.junit.jupiter.api.Test;

class SettingsRequestRulesTest {
    private final Validator validator = ValidatorFactory.newBuilder().build();

    @Test
    void aThresholdPatchNeedsBothCategories() throws ValidationException {
        CategoryThresholds thresholds = CategoryThresholds.newBuilder().setMedium(4).setHabitual(8).setPointExpiryMonths(6).build();

        assertThat(valid(PatchStatusThresholdSettingsRequest.newBuilder().build())).isFalse();
        assertThat(valid(PatchStatusThresholdSettingsRequest.newBuilder()
            .setSettings(OffenderThresholdSettings.newBuilder().setSocial(thresholds)).build())).isFalse();
        assertThat(valid(PatchStatusThresholdSettingsRequest.newBuilder()
            .setSettings(OffenderThresholdSettings.newBuilder().setSocial(thresholds).setGameplay(thresholds)).build())).isTrue();
    }

    @Test
    void aTicketFormPatchNeedsItsSettings() throws ValidationException {
        assertThat(valid(PatchTicketFormSettingsRequest.newBuilder().build())).isFalse();
        assertThat(valid(PatchTicketFormSettingsRequest.newBuilder().setSettings(TicketFormSettings.getDefaultInstance()).build()))
            .isTrue();
    }

    @Test
    void aPunishmentDefaultsPatchNeedsItsSettings() throws ValidationException {
        assertThat(valid(PatchPunishmentDefaultSettingsRequest.newBuilder().build())).isFalse();
        assertThat(valid(PatchPunishmentDefaultSettingsRequest.newBuilder()
            .setSettings(PunishmentDefaultSettings.getDefaultInstance()).build())).isTrue();
    }

    @Test
    void aPunishmentTypeCategoryIsOneOfTheKnownCategories() throws ValidationException {
        for (String category : new String[] {"Urban Ban", "Kickback", "gameplay", ""}) {
            assertThat(valid(PunishmentTypeRequest.newBuilder().setName("Griefing").setCategory(category).build()))
                .as(category).isFalse();
        }
        for (String category : new String[] {"Social", "Gameplay", "Administrative"}) {
            assertThat(valid(PunishmentTypeRequest.newBuilder().setName("Griefing").setCategory(category).build()))
                .as(category).isTrue();
        }
    }

    @Test
    void aPunishmentTypePatchChecksOnlyTheFieldsItSends() throws ValidationException {
        assertThat(valid(PunishmentTypeRequest.newBuilder().setPlayerDescription("Changed").build())).isTrue();
        assertThat(valid(PunishmentTypeRequest.newBuilder().setName("").build())).isFalse();
        assertThat(valid(PunishmentTypeRequest.newBuilder().setPlayerDescription("d".repeat(2001)).build())).isFalse();
    }

    @Test
    void aReplayRetentionPatchBoundsOnlyTheDaysItSends() throws ValidationException {
        assertThat(valid(PatchReplayRetentionSettingsRequest.newBuilder().setEnabled(false).build())).isTrue();
        assertThat(valid(PatchReplayRetentionSettingsRequest.newBuilder().setDays(365).build())).isTrue();
        assertThat(valid(PatchReplayRetentionSettingsRequest.newBuilder().setDays(0).build())).isFalse();
        assertThat(valid(PatchReplayRetentionSettingsRequest.newBuilder().setDays(366).build())).isFalse();
        assertThat(valid(PatchReplayRetentionSettingsRequest.newBuilder().setExpectedVersion(-1).build())).isFalse();
    }

    private boolean valid(Message message) throws ValidationException {
        return validator.validate(message).isSuccess();
    }
}
