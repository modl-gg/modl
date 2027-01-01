package gg.modl.backend.appeal.service;

import static gg.modl.backend.ticket.form.FormExamples.requireOutcome;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.punishment.type.AppealForm;
import gg.modl.backend.ticket.form.FormExamples;
import gg.modl.backend.ticket.form.FormExamples.AppealExample;
import gg.modl.backend.ticket.form.FormIntake;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OfferedAppealFormTest {
    private final FormIntake intake = FormExamples.intake();

    @Test
    void appealFormsAreCheckedLikeThePage() throws IOException {
        for (AppealExample example : FormExamples.load().appeals()) {
            requireOutcome(example.name(), example.accepted(), example.refused(),
                () -> FormExamples.intake(example.visitorStorageFull()).accept(OfferedAppealForm.of(example.form()), example.answers(), example.attachments(), FormExamples.OPENING));
        }
    }

    @Test
    void aTypeWithoutAnAppealFormAsksForAReason() {
        for (AppealForm form : new AppealForm[]{null, new AppealForm()}) {
            requireOutcome("too short", null, List.of("reason"),
                () -> intake.accept(OfferedAppealForm.of(form), Map.of("reason", "Sorry"), List.of(), FormExamples.OPENING));
            requireOutcome("long enough", Map.of("reason", "I am sorry"), null,
                () -> intake.accept(OfferedAppealForm.of(form), Map.of("reason", "I am sorry"), List.of(), FormExamples.OPENING));
            assertThat(intake.accept(OfferedAppealForm.of(form), Map.of("reason", "I am sorry"), List.of(), FormExamples.OPENING).message())
                .isEqualTo("**Appeal reason:** I am sorry");
        }
    }
}
