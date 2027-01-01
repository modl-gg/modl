package gg.modl.backend.ticket.form;

import gg.modl.backend.infrastructure.exception.FieldProblem;
import gg.modl.backend.infrastructure.exception.FieldValidationException;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.ticket.content.TicketContentService;
import gg.modl.backend.ticket.content.TicketInputLimits;
import gg.modl.backend.ticket.media.TicketUploads;
import gg.modl.backend.ticket.media.VisitorUploadFolders;
import gg.modl.backend.ticket.settings.TicketFormSettings.FormField;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class FormIntake {
    private static final String FIELD_ID = "fieldId";

    private final TicketContentService contentService;
    private final TicketUploads ticketUploads;
    private final StorageLimitPolicy storageLimits;

    public AcceptedForm accept(OfferedForm offered, @Nullable Map<String, Object> submittedAnswers,
                               @Nullable List<Object> submittedFiles, VisitorUploadFolders folders) {
        Map<String, Object> given = submittedAnswers == null ? Map.of() : submittedAnswers;
        List<FormField> shown = ShownFields.of(offered.form(), given);
        Set<String> shownFileFields = shown.stream().filter(FormIntake::takesFiles).map(FormField::getId).collect(Collectors.toSet());
        TicketUploads.Attached kept = ticketUploads.attach(
            contentService.visitorAttachments(submittedFiles, folders).stream()
                .filter(file -> fieldOf(file).map(shownFileFields::contains).orElse(true))
                .toList(),
            answersTo(shown, given));
        Map<String, Object> answers = Objects.requireNonNullElse(kept.formData(), Map.of());

        Map<String, Object> messageAnswers = new LinkedHashMap<>(answers);
        List<Object> files = new ArrayList<>(kept.attachments());
        Set<String> fieldsWithFiles = kept.attachments().stream().map(FormIntake::fieldOf).flatMap(Optional::stream)
            .collect(Collectors.toSet());
        for (String fieldId : shownFileFields) {
            List<Object> answered = contentService.visitorFilesIn(answers.get(fieldId), folders);
            if (!answered.isEmpty()) {
                files.addAll(answered);
                fieldsWithFiles.add(fieldId);
            }
            messageAnswers.remove(fieldId);
        }
        requireComplete(shown, answers, fieldsWithFiles, offered.shortestExplanation());
        TicketInputLimits.requireAnswers(messageAnswers);
        return new AcceptedForm(answers, contentService.buildFormDataContent(messageAnswers, labelsOf(shown)),
            contentService.openingAttachments(files));
    }

    public AcceptedForm draft(OfferedForm offered, @Nullable Map<String, Object> answers, @Nullable List<Object> files,
                              VisitorUploadFolders folders) {
        Map<String, Object> given = answers == null ? Map.of() : answers;
        ShownFields.of(offered.form(), given).stream()
            .filter(FormIntake::takesFiles)
            .forEach(field -> contentService.visitorFilesIn(given.get(field.getId()), folders));
        return AcceptedForm.unfinished(answers, ticketUploads.stored(contentService.visitorAttachments(files, folders)));
    }

    private static Map<String, String> labelsOf(List<FormField> shown) {
        return shown.stream()
            .filter(field -> !FieldAnswer.isBlank(field.getLabel()))
            .collect(Collectors.toMap(FormField::getId, FormField::getLabel, (first, second) -> first));
    }

    private void requireComplete(List<FormField> shown, Map<String, Object> answers, Set<String> fieldsWithFiles,
                                 int shortestExplanation) {
        List<FieldProblem> problems = shown.stream()
            .flatMap(field -> AnswerCheck
                .problemOf(field, answers.get(field.getId()), fieldsWithFiles.contains(field.getId()), shortestExplanation)
                .filter(problem -> !isExcused(field, problem))
                .stream())
            .toList();
        if (!problems.isEmpty()) {
            throw new FieldValidationException(problems);
        }
    }

    private boolean isExcused(FormField field, FieldProblem problem) {
        return takesFiles(field) && AnswerCheck.REQUIRED.equals(problem.code()) && !storageLimits.acceptsVisitorFiles();
    }

    private static Map<String, Object> answersTo(List<FormField> shown, Map<String, Object> given) {
        Set<String> shownIds = shown.stream().map(FormField::getId).collect(Collectors.toSet());
        Map<String, Object> answers = new LinkedHashMap<>();
        given.forEach((fieldId, answer) -> {
            if (shownIds.contains(fieldId) && FieldAnswer.isGiven(answer)) {
                answers.put(fieldId, answer);
            }
        });
        return answers;
    }

    private static boolean takesFiles(FormField field) {
        return FieldType.drawnFor(field.getType()) == FieldType.FILE_UPLOAD;
    }

    private static Optional<String> fieldOf(Object file) {
        return file instanceof Map<?, ?> details && details.get(FIELD_ID) instanceof String fieldId && !fieldId.isEmpty()
            ? Optional.of(fieldId)
            : Optional.empty();
    }
}
