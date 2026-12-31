package gg.modl.backend.ticket.content;

import gg.modl.backend.ticket.data.TicketReply;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

public final class ReplyText {
    private static final String FILE_NAME = "fileName";
    private static final String SEPARATOR = ", ";

    private ReplyText() {
    }

    public static @Nullable String orFileNames(TicketReply reply) {
        String content = reply.getContent();
        if (content != null && !content.isBlank()) {
            return content;
        }
        String fileNames = fileNames(reply.getAttachments());
        return fileNames.isEmpty() ? content : fileNames;
    }

    private static String fileNames(@Nullable List<Object> attachments) {
        return attachments == null ? "" : attachments.stream()
            .map(attachment -> attachment instanceof Map<?, ?> file ? file.get(FILE_NAME) : null)
            .filter(Objects::nonNull)
            .map(Object::toString)
            .collect(Collectors.joining(SEPARATOR));
    }
}
