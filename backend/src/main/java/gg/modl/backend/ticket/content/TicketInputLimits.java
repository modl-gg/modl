package gg.modl.backend.ticket.content;

import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.database.text.VisibleText;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.proto.ProtoFieldRules;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.repository.ThreadSize;
import gg.modl.proto.modl.v1.AddReplyRequest;
import org.jspecify.annotations.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Map;

public final class TicketInputLimits {
    public static final int MAX_TEXT_BYTES = 256 * 1024;
    public static final int MAX_LINE_BYTES = 4 * 1024;
    public static final int MAX_FORM_BYTES = 512 * 1024;
    public static final int MAX_FORM_ENTRIES = 120;
    public static final int MAX_ATTACHMENTS = 20;
    public static final int MAX_MESSAGE_CHARACTERS =
        ProtoFieldRules.maxLength(AddReplyRequest.getDescriptor(), "content");
    public static final int MAX_THREAD_REPLIES_FOR_PLAYERS = 200;
    public static final int MAX_PLAYER_THREAD_CHARACTERS = 1_000_000;
    public static final int MAX_STAFF_THREAD_CHARACTERS = 2_000_000;
    public static final int MAX_DATA_ENTRIES = 100;
    public static final int MAX_DATA_BYTES = 64 * 1024;
    public static final int MAX_SEARCH_CHARACTERS = 256;
    public static final int MAX_FILTER_VALUES = 50;
    public static final String STAFF_TEXT_FULL = "TICKET_STAFF_TEXT_FULL";
    public static final String THREAD_FULL = "TICKET_THREAD_FULL";

    private static final String INVALID_ARGUMENT = "INVALID_ARGUMENT";

    private TicketInputLimits() {
    }

    public static void requireText(String field, @Nullable String value) {
        requireBytes(field, value, MAX_TEXT_BYTES);
    }

    public static void requireLine(String field, @Nullable String value) {
        requireBytes(field, value, MAX_LINE_BYTES);
    }

    public static void requireMessage(String field, @Nullable String content) {
        if (TextLimits.exceeds(content, MAX_MESSAGE_CHARACTERS)) {
            throw new ValidationException(field + " must be at most " + MAX_MESSAGE_CHARACTERS + " characters", INVALID_ARGUMENT);
        }
    }

    public static void requireContent(TicketReply reply) {
        if (!VisibleText.isIn(reply.getContent()) && AttachmentUrls.all(reply.getAttachments()).isEmpty()) {
            throw new ValidationException("A reply needs a message or a file", INVALID_ARGUMENT);
        }
    }

    public static String shortened(String message) {
        return TextLimits.exceeds(message, MAX_MESSAGE_CHARACTERS)
            ? message.substring(0, message.offsetByCodePoints(0, MAX_MESSAGE_CHARACTERS))
            : message;
    }

    public static void requireAnswers(@Nullable Map<String, ?> form) {
        if (form != null) {
            form.forEach((field, answer) -> {
                requireLine("field", field);
                if (!FormAnswerText.isPlain(answer)) {
                    throw new ValidationException(field + " has the wrong kind of answer", INVALID_ARGUMENT);
                }
                requireMessage(field, FormAnswerText.asSubmitted(answer));
            });
        }
    }

    public static void requireRoomForPlayerReply(ThreadSize thread, int addedCharacters) {
        if (thread.replies() >= MAX_THREAD_REPLIES_FOR_PLAYERS
            || (long) thread.playerCharacters() + addedCharacters > MAX_PLAYER_THREAD_CHARACTERS) {
            throw new ConflictException("This conversation is full; staff will continue it", THREAD_FULL);
        }
    }

    public static void requireRoomForStaffText(ThreadSize thread, int addedCharacters) {
        if ((long) thread.staffCharacters() + addedCharacters > MAX_STAFF_THREAD_CHARACTERS) {
            throw new ConflictException("This ticket has no room for more staff replies and notes", STAFF_TEXT_FULL);
        }
    }

    public static void requireNote(@Nullable String text) {
        if (!VisibleText.isIn(text)) {
            throw new ValidationException("A note needs text", INVALID_ARGUMENT);
        }
    }

    public static void requireSearch(String field, @Nullable String text) {
        if (TextLimits.exceeds(text, MAX_SEARCH_CHARACTERS)) {
            throw new ValidationException(field + " must be at most " + MAX_SEARCH_CHARACTERS + " characters", INVALID_ARGUMENT);
        }
    }

    public static void requireFilterValues(String field, Collection<String> values) {
        requireCount(field, values.size(), MAX_FILTER_VALUES);
    }

    public static void requireData(Map<String, ?> data) {
        requireCount("data", data.size(), MAX_DATA_ENTRIES);
        requireBytes("data", data.toString(), MAX_DATA_BYTES);
    }

    public static void requireForm(String field, @Nullable Map<String, ?> form) {
        if (form != null) {
            requireCount(field, form.size(), MAX_FORM_ENTRIES);
            requireBytes(field, form.toString(), MAX_FORM_BYTES);
        }
    }

    public static void requireAttachments(@Nullable Collection<?> attachments) {
        if (attachments != null) {
            requireCount("attachments", attachments.size(), MAX_ATTACHMENTS);
        }
    }

    private static void requireBytes(String field, @Nullable String value, int maxBytes) {
        if (value != null && value.getBytes(StandardCharsets.UTF_8).length > maxBytes) {
            throw new ValidationException(field + " must be at most " + maxBytes + " bytes", INVALID_ARGUMENT);
        }
    }

    private static void requireCount(String field, int count, int maxCount) {
        if (count > maxCount) {
            throw new ValidationException(field + " must have at most " + maxCount + " entries", INVALID_ARGUMENT);
        }
    }
}
