package gg.modl.backend.ticket.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.FieldProblem;
import gg.modl.backend.infrastructure.exception.FieldValidationException;
import gg.modl.backend.punishment.type.AppealForm;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.repository.StorageFileRepository;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.content.TicketContentService;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.media.TicketUploads;
import gg.modl.backend.ticket.media.VisitorUploadFolders;
import gg.modl.backend.ticket.settings.TicketFormSettings.FormField;
import gg.modl.backend.ticket.settings.TicketFormSettings.TicketForm;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

public record FormExamples(List<TicketExample> tickets, List<AppealExample> appeals, EmailExamples emails) {
    public static final VisitorUploadFolders OPENING = VisitorUploadFolders.forOpening(TicketCategory.SUPPORT);
    private static final String GOLDEN = "/golden/form-answers.json";

    public static FormExamples load() throws IOException {
        try (InputStream golden = Objects.requireNonNull(FormExamples.class.getResourceAsStream(GOLDEN))) {
            return JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).build()
                .readValue(golden, FormExamples.class);
        }
    }

    public static FormIntake intake() {
        return intake(false);
    }

    public static FormIntake intake(boolean visitorStorageFull) {
        StorageFileRepository files = mock(StorageFileRepository.class);
        when(files.markAttached(any())).thenAnswer(invocation -> invocation.<Collection<String>>getArgument(0).size());
        StorageLimitPolicy limits = mock(StorageLimitPolicy.class);
        when(limits.acceptsVisitorFiles()).thenReturn(!visitorStorageFull);
        return new FormIntake(new TicketContentService(TicketHarness.localUrls()),
            new TicketUploads(TicketHarness.localUrls(), files), limits);
    }

    public static TicketForm textForm(String... fieldIds) {
        return form(Arrays.stream(fieldIds).map(id -> field(id, "text")).toArray(FormField[]::new));
    }

    public static TicketForm form(FormField... fields) {
        return TicketForm.builder().fields(List.of(fields)).build();
    }

    public static FormField field(String id, String type) {
        return FormField.builder().id(id).type(type).label(id).build();
    }

    static List<Object> filesFor(List<String> fieldIds) {
        return Objects.requireNonNullElse(fieldIds, List.<String>of()).stream()
            .<Object>map(id -> Map.of("url", TicketHarness.UPLOAD_URL + "-" + id, "fieldId", id))
            .toList();
    }

    public static void requireOutcome(String name, Map<String, Object> accepted, List<String> refused, Supplier<AcceptedForm> submission) {
        if (accepted != null) {
            assertThat(submission.get().answers()).as(name).isEqualTo(accepted);
            return;
        }
        FieldValidationException refusal = catchThrowableOfType(FieldValidationException.class, submission::get);
        assertThat(refusal).as(name).isNotNull();
        assertThat(refusal.problems()).as(name).extracting(FieldProblem::field).isEqualTo(refused);
    }

    public record TicketExample(String name, TicketForm form, Map<String, Object> answers, List<String> files, String email,
                                boolean emailAuth, boolean emailDelivery, boolean visitorStorageFull,
                                Map<String, Object> accepted, List<String> refused, String keptEmail, boolean emailCodes) {
        public TicketExample {
            form.setFields(Objects.requireNonNullElse(form.getFields(), List.of()));
            form.setSections(Objects.requireNonNullElse(form.getSections(), List.of()));
        }
    }

    public record EmailExamples(List<String> accepted, List<String> refused) {
    }

    public record AppealExample(String name, AppealForm form, Map<String, Object> answers, List<String> files,
                                boolean visitorStorageFull, Map<String, Object> accepted, List<String> refused) {
        public List<Object> attachments() {
            return filesFor(files);
        }
    }
}
