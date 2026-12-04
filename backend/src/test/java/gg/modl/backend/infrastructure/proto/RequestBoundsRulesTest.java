package gg.modl.backend.infrastructure.proto;

import static org.assertj.core.api.Assertions.assertThat;

import build.buf.protovalidate.Validator;
import build.buf.protovalidate.ValidatorFactory;
import build.buf.protovalidate.exceptions.ValidationException;
import com.google.protobuf.Message;
import gg.modl.proto.modl.v1.AppealForm;
import gg.modl.proto.modl.v1.FormField;
import gg.modl.proto.modl.v1.InviteStaffRequest;
import gg.modl.proto.modl.v1.Label;
import gg.modl.proto.modl.v1.MinecraftUpdateStaffRoleRequest;
import gg.modl.proto.modl.v1.PatchGeneralSettingsRequest;
import gg.modl.proto.modl.v1.PatchTicketLabelSettingsRequest;
import gg.modl.proto.modl.v1.PresignUploadRequest;
import gg.modl.proto.modl.v1.PunishmentTypeRequest;
import gg.modl.proto.modl.v1.ReorderRolesRequest;
import gg.modl.proto.modl.v1.ReplaySettings;
import gg.modl.proto.modl.v1.TicketForm;
import gg.modl.proto.modl.v1.UpdateReplaySettingsRequest;
import gg.modl.proto.modl.v1.UpdateWebhookSettingsRequest;
import gg.modl.proto.modl.v1.WebhookEmbedTemplateRequest;
import java.util.Collections;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class RequestBoundsRulesTest {
    private final Validator validator = ValidatorFactory.newBuilder().build();

    @Test
    void requestListsAndTextsThatWereUnboundedAreRefused() throws ValidationException {
        assertInvalid(InviteStaffRequest.newBuilder().setRole("Helper")
            .addAllEmails(IntStream.range(0, 51).mapToObj(index -> index + "@example.com").toList()).build());
        assertInvalid(MinecraftUpdateStaffRoleRequest.newBuilder().setRole("Helper").setIssuerId("i".repeat(65)).build());
        assertInvalid(UpdateWebhookSettingsRequest.newBuilder().setDiscordAdminRoleId("@everyone").build());
        assertInvalid(TicketForm.newBuilder().addFields(FormField.newBuilder()
            .addAllOptions(Collections.nCopies(101, "option"))).build());
        assertInvalid(PunishmentTypeRequest.newBuilder().setName("n".repeat(65)).setCategory("Gameplay")
            .setAppealForm(AppealForm.newBuilder().build()).build());
        assertInvalid(ReorderRolesRequest.newBuilder()
            .addAllRoleOrder(Collections.nCopies(201, ReorderRolesRequest.RoleOrderItem.newBuilder().setId("r").build())).build());
        assertInvalid(PresignUploadRequest.newBuilder().setUploadType("ticket").setFileName("f".repeat(256))
            .setContentType("image/png").setFileSize(1).build());
        assertInvalid(UpdateReplaySettingsRequest.newBuilder().setExpectedVersion(-1).setSettings(validReplaySettings()).build());
    }

    @Test
    void ordinaryRequestsStillPass() throws ValidationException {
        assertThat(validator.validate(InviteStaffRequest.newBuilder().setRole("Helper").addEmails("new@example.com").build())
            .isSuccess()).isTrue();
        assertThat(validator.validate(UpdateWebhookSettingsRequest.newBuilder().setDiscordAdminRoleId("123456789012345678").build())
            .isSuccess()).isTrue();
        assertThat(validator.validate(MinecraftUpdateStaffRoleRequest.newBuilder().setRole("Helper").setIssuerId("staff-id").build())
            .isSuccess()).isTrue();
        assertThat(validator.validate(UpdateReplaySettingsRequest.newBuilder().setExpectedVersion(0)
            .setSettings(validReplaySettings()).build()).isSuccess()).isTrue();
    }

    @Test
    void iconUrlsAndTicketLabelsOverTheirLimitsAreRefused() throws ValidationException {
        assertInvalid(PatchGeneralSettingsRequest.newBuilder().setPanelIconUrl("u".repeat(2049)).build());
        assertInvalid(PatchGeneralSettingsRequest.newBuilder().setHomepageIconUrl("u".repeat(2049)).build());
        assertInvalid(PatchTicketLabelSettingsRequest.newBuilder()
            .addAllLabels(Collections.nCopies(101, validLabel().build())).build());
        assertInvalid(PatchTicketLabelSettingsRequest.newBuilder().addLabels(validLabel().setName("n".repeat(65))).build());
        assertInvalid(PatchTicketLabelSettingsRequest.newBuilder().addLabels(validLabel().setName("  ")).build());
        assertInvalid(PatchTicketLabelSettingsRequest.newBuilder().addLabels(validLabel().setColor("red")).build());
        assertInvalid(PatchTicketLabelSettingsRequest.newBuilder().addLabels(validLabel().setDescription("d".repeat(513))).build());

        assertThat(validator.validate(PatchGeneralSettingsRequest.newBuilder().setPanelIconUrl("u".repeat(2048)).build())
            .isSuccess()).isTrue();
        assertThat(validator.validate(PatchTicketLabelSettingsRequest.newBuilder()
            .addAllLabels(Collections.nCopies(100, validLabel().build())).build()).isSuccess()).isTrue();
    }

    @Test
    void webhookEmbedColorsAreSixHexDigitsWithAnOptionalHashOrEmpty() throws ValidationException {
        for (String accepted : new String[] {"#3498db", "3498DB", ""}) {
            assertThat(validator.validate(WebhookEmbedTemplateRequest.newBuilder().setColor(accepted).build()).isSuccess())
                .as(accepted).isTrue();
        }
        assertInvalid(WebhookEmbedTemplateRequest.newBuilder().setColor("#fff").build());
        assertInvalid(WebhookEmbedTemplateRequest.newBuilder().setColor("red").build());
    }

    private static Label.Builder validLabel() {
        return Label.newBuilder().setName("Bug").setColor("#ef4444").setDescription("Something is broken");
    }

    private static ReplaySettings validReplaySettings() {
        return ReplaySettings.newBuilder()
            .setWindowSeconds(60)
            .setRadiusBlocks(32)
            .setMemoryBudgetMb(64)
            .setAnticheatName("Grim")
            .build();
    }

    private void assertInvalid(Message message) throws ValidationException {
        assertThat(validator.validate(message).isSuccess()).as(message.getDescriptorForType().getName()).isFalse();
    }
}
