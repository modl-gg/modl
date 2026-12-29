package gg.modl.backend.settings.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import build.buf.protovalidate.Validator;
import build.buf.protovalidate.ValidatorFactory;
import build.buf.protovalidate.exceptions.ValidationException;
import com.google.protobuf.Message;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.punishment.type.DefaultPunishmentTypes;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.ticket.settings.DefaultTicketForms;
import gg.modl.backend.ticket.settings.TicketFormSettings;
import gg.modl.backend.ticket.settings.TicketFormSettingsService;
import gg.modl.proto.modl.v1.PatchTicketFormSettingsRequest;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProvisionedFormsValidationTest {
    private final Validator validator = ValidatorFactory.newBuilder().build();

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void theProvisionedTicketFormsCanBeSavedUnchanged() throws ValidationException {
        kit.store("ticketForms", SettingsCodec.toDocument(DefaultTicketForms.create()));
        TicketFormSettingsService service = new TicketFormSettingsService(kit.documents(), mock(PanelActionAuditor.class));
        TicketFormSettings forms = service.getTicketFormSettings(kit.server());

        assertValid(PatchTicketFormSettingsRequest.newBuilder()
            .setExpectedVersion(kit.version("ticketForms"))
            .setSettings(PanelSettingsProtoMapper.toTicketFormSettings(forms))
            .build());
        long version = kit.version("ticketForms");
        assertThat(service.patchTicketFormSettings(kit.server(), "owner@example.com", version, forms).version())
            .isGreaterThanOrEqualTo(version);
    }

    @Test
    void theDefaultAppealFormsCanBeSavedUnchanged() throws ValidationException {
        for (PunishmentType type : DefaultPunishmentTypes.getAll()) {
            assertValid(PanelSettingsProtoMapper.toPunishmentType(type, type.silentByDefault()));
        }
    }

    private void assertValid(Message message) throws ValidationException {
        assertThat(validator.validate(message).getViolations()).as(message.getDescriptorForType().getName()).isEmpty();
    }
}
