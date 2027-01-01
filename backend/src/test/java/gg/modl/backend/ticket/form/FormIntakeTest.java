package gg.modl.backend.ticket.form;

import static gg.modl.backend.ticket.form.FormExamples.field;
import static gg.modl.backend.ticket.form.FormExamples.form;
import static gg.modl.backend.ticket.form.FormExamples.requireOutcome;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;

import gg.modl.backend.infrastructure.exception.FieldProblem;
import gg.modl.backend.infrastructure.exception.FieldValidationException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.access.ContactEmailPolicy;
import gg.modl.backend.ticket.content.TicketContentService;
import gg.modl.backend.ticket.content.TicketInputLimits;
import gg.modl.backend.ticket.form.FormExamples.TicketExample;
import gg.modl.backend.ticket.settings.TicketFormSettings.FormField;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class FormIntakeTest {
    private final FormIntake intake = FormExamples.intake();

    @Test
    void ticketFormsAreCheckedLikeThePage() throws IOException {
        for (TicketExample example : FormExamples.load().tickets()) {
            requireOutcome(example.name(), example.accepted(), example.refused(), () -> submit(example));
        }
    }

    @Test
    void anAnswerOfTheWrongKindOrOutsideTheOptionsIsRefused() {
        FormField kind = field("kind", "dropdown");
        kind.setOptions(List.of("Bug", "Idea"));
        FormField areas = field("areas", "checkboxes");
        areas.setOptions(List.of("Chat", "Combat"));
        OfferedForm offered = OfferedForm.ofTicket(form(field("what", "text"), field("more", "textarea"), kind, areas,
            field("agree", "checkbox"), field("proof", "file_upload")));

        assertThat(problems(offered, Map.of("what", List.of("Lag"), "more", 5.0, "kind", "Forged", "areas", List.of("Chat", "Forged"),
            "agree", "maybe", "proof", "shot.png")))
            .extracting(FieldProblem::field, FieldProblem::code)
            .containsExactly(
                tuple("what", "WRONG_KIND"),
                tuple("more", "WRONG_KIND"),
                tuple("kind", "NOT_AN_OPTION"),
                tuple("areas", "NOT_AN_OPTION"),
                tuple("agree", "WRONG_KIND"),
                tuple("proof", "WRONG_KIND"));
        assertThat(problems(offered, Map.of("areas", List.of(Map.of("a", "b"))))).extracting(FieldProblem::code)
            .containsExactly("WRONG_KIND");
    }

    @Test
    void anUnknownAnswerAndAFileForAnUnknownFieldAreLeftOut() {
        AcceptedForm accepted = intake.accept(OfferedForm.ofTicket(form(field("what", "text"))),
            Map.of("what", "Lag", "forged", "text"),
            List.of(Map.of("url", TicketHarness.UPLOAD_URL, "fieldId", "forged"), Map.of("url", TicketHarness.UPLOAD_URL + "2")), FormExamples.OPENING);

        assertThat(accepted.answers()).isEqualTo(Map.of("what", "Lag"));
        assertThat(accepted.message()).isEqualTo("**what:** Lag");
        assertThat(accepted.attachments()).extracting(file -> (Object) ((Map<?, ?>) file).get("url"))
            .containsExactly(TicketHarness.UPLOAD_URL + "2");
    }

    @Test
    void linksInAFileAnswerBecomeAttachmentsAndCountTowardTheLimit() {
        FormField proof = field("proof", "file_upload");
        proof.setRequired(true);
        OfferedForm offered = OfferedForm.ofTicket(form(proof));
        List<String> most = IntStream.range(0, TicketInputLimits.MAX_ATTACHMENTS).mapToObj(index -> TicketHarness.UPLOAD_URL + index).toList();

        AcceptedForm accepted = intake.accept(offered, Map.of("proof", most), List.of(), FormExamples.OPENING);

        assertThat(accepted.attachments()).hasSize(TicketInputLimits.MAX_ATTACHMENTS);
        assertThat(accepted.message()).isEmpty();
        assertThatThrownBy(() -> intake.accept(offered, Map.of("proof", most), files(100, 1), FormExamples.OPENING))
            .isInstanceOf(ValidationException.class)
            .hasMessage("attachments must have at most 20 entries");
    }

    @Test
    void aFileAnswerMustBeAnUploadOfThisTicketInADraftToo() {
        OfferedForm offered = OfferedForm.ofTicket(form(field("proof", "file_upload"), field("what", "text")));
        List<Object> refused = List.of(
            "https://example.com/evidence.png",
            List.of(TicketHarness.UPLOAD_URL, "https://example.com/evidence.png"),
            List.of(Map.of("url", TicketHarness.OBJECTS_PREFIX + "modl_instance/tickets/T-2/shot.png")));

        for (Object answer : refused) {
            Map<String, Object> answers = Map.of("proof", answer);
            assertThatThrownBy(() -> intake.accept(offered, answers, List.of(), FormExamples.OPENING))
                .isInstanceOfSatisfying(ValidationException.class,
                    refusal -> assertThat(refusal.getMachineCode()).isEqualTo(TicketContentService.NOT_UPLOADED_CODE));
            assertThatThrownBy(() -> intake.draft(offered, answers, List.of(), FormExamples.OPENING))
                .isInstanceOfSatisfying(ValidationException.class,
                    refusal -> assertThat(refusal.getMachineCode()).isEqualTo(TicketContentService.NOT_UPLOADED_CODE));
        }
        assertThat(intake.accept(offered, Map.of("what", "see https://example.com/evidence.png"), List.of(), FormExamples.OPENING).message())
            .contains("https://example.com/evidence.png");
    }

    @Test
    void theJoinedTextOfAListIsBounded() {
        List<String> options = IntStream.range(0, 50).mapToObj(index -> index + "x".repeat(100)).toList();
        FormField areas = field("areas", "checkboxes");
        areas.setOptions(options);

        assertThatThrownBy(() -> intake.accept(OfferedForm.ofTicket(form(areas)), Map.of("areas", options), List.of(), FormExamples.OPENING))
            .isInstanceOf(ValidationException.class)
            .hasMessage("areas must be at most 4000 characters");
    }

    @Test
    void theMessageNamesTheFieldsAsTheOfferedFormDoes() {
        FormField what = field("what_happened", "text");
        what.setLabel("What happened?");
        FormField where = field("whereWasIt", "text");
        where.setLabel(" ");

        AcceptedForm accepted = intake.accept(OfferedForm.ofTicket(form(what, where)),
            Map.of("what_happened", "Lag"), List.of(), FormExamples.OPENING);
        AcceptedForm unlabelled = intake.accept(OfferedForm.ofTicket(form(what, where)), Map.of("whereWasIt", "Spawn"), List.of(), FormExamples.OPENING);

        assertThat(accepted.message()).isEqualTo("**What happened?** Lag");
        assertThat(unlabelled.message()).isEqualTo("**Where Was It:** Spawn");
    }

    private List<FieldProblem> problems(OfferedForm offered, Map<String, Object> answers) {
        return catchThrowableOfType(FieldValidationException.class, () -> intake.accept(offered, answers, List.of(), FormExamples.OPENING)).problems();
    }

    private static AcceptedForm submit(TicketExample example) {
        ContactEmailPolicy emails = new ContactEmailPolicy(example::emailDelivery);
        boolean emailCodes = emails.opensWithEmailCodes(example.form(), example.emailAuth());
        String keptEmail = emails.accept(example.email(), emails.forTickets(example.form(), emailCodes));
        AcceptedForm accepted = FormExamples.intake(example.visitorStorageFull()).accept(OfferedForm.ofTicket(example.form()), example.answers(), FormExamples.filesFor(example.files()), FormExamples.OPENING);
        assertThat(keptEmail).as(example.name()).isEqualTo(example.keptEmail());
        assertThat(emailCodes).as(example.name()).isEqualTo(example.emailCodes());
        return accepted;
    }

    private static List<Object> files(int first, int count) {
        return IntStream.range(first, first + count)
            .<Object>mapToObj(index -> Map.of("url", TicketHarness.UPLOAD_URL + index, "fileName", "shot.png"))
            .toList();
    }
}
