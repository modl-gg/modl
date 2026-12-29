package gg.modl.backend.punishment.service;

import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.punishment.dto.request.CreateEvidenceRequest;
import gg.modl.backend.punishment.dto.request.CreateNoteRequest;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import java.util.Collection;
import java.util.Map;
import org.jspecify.annotations.Nullable;

final class PunishmentCreationLimits {
    private static final String INVALID_ARGUMENT = "INVALID_ARGUMENT";

    private PunishmentCreationLimits() {
    }

    static void require(CreatePunishmentRequest request, PunishmentTerms terms) {
        requireData(request.data());
        requireTerms(terms);
        requireCount("notes", request.notes(), RequestValidationLimits.PLAYER_PUNISHMENT_NOTES_MAX_ENTRIES);
        requireCount("evidence", request.evidence(), RequestValidationLimits.PLAYER_PUNISHMENT_EVIDENCE_MAX_ENTRIES);
        requireCount("attachedTicketIds", request.attachedTicketIds(), RequestValidationLimits.PLAYER_PUNISHMENT_TICKETS_MAX_ENTRIES);
        if (request.notes() != null) {
            for (CreateNoteRequest note : request.notes()) {
                requireLength("note text", note.text(), RequestValidationLimits.PLAYER_NOTE_TEXT_MAX_LENGTH);
            }
        }
        if (request.evidence() != null) {
            for (CreateEvidenceRequest evidence : request.evidence()) {
                requireLength("evidence text", evidence.text(), RequestValidationLimits.EVIDENCE_TEXT_MAX_LENGTH);
                requireLength("evidence URL", evidence.fileUrl(), RequestValidationLimits.EVIDENCE_URL_MAX_LENGTH);
                requireLength("evidence file name", evidence.fileName(), RequestValidationLimits.FILE_NAME_MAX_LENGTH);
            }
        }
        if (request.attachedTicketIds() != null) {
            for (String ticketId : request.attachedTicketIds()) {
                requireLength("ticket id", ticketId, RequestValidationLimits.ID_MAX_LENGTH);
            }
        }
    }

    static void requireData(@Nullable Map<String, Object> data) {
        if (data != null && data.size() > RequestValidationLimits.PLAYER_PUNISHMENT_DATA_MAX_ENTRIES) {
            throw new ValidationException("data must contain no more than "
                + RequestValidationLimits.PLAYER_PUNISHMENT_DATA_MAX_ENTRIES + " entries", INVALID_ARGUMENT);
        }
    }

    private static void requireTerms(PunishmentTerms terms) {
        if (TextLimits.exceeds(terms.reason(), RequestValidationLimits.PLAYER_PUNISHMENT_REASON_MAX_LENGTH)) {
            throw new ValidationException("reason must be at most "
                + RequestValidationLimits.PLAYER_PUNISHMENT_REASON_MAX_LENGTH + " characters", INVALID_ARGUMENT);
        }
        PunishmentDurationLimit.require(terms.duration());
        PunishmentSeverities.requireAccepted(terms.severity());
    }

    private static void requireCount(String field, @Nullable Collection<?> values, int max) {
        if (values != null && values.size() > max) {
            throw new ValidationException("A punishment can be created with at most " + max + " " + field, INVALID_ARGUMENT);
        }
    }

    private static void requireLength(String field, @Nullable String value, int max) {
        if (TextLimits.exceeds(value, max)) {
            throw new ValidationException("The " + field + " must be at most " + max + " characters", INVALID_ARGUMENT);
        }
    }
}
