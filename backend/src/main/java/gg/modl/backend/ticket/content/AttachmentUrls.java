package gg.modl.backend.ticket.content;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public final class AttachmentUrls {
    private static final String URL = "url";

    private AttachmentUrls() {
    }

    public static @Nullable String of(@Nullable Object attachment) {
        Object url = attachment instanceof Map<?, ?> file ? file.get(URL) : attachment;
        return url instanceof String text && !text.isBlank() ? text.trim() : null;
    }

    public static List<String> all(@Nullable List<Object> attachments) {
        return attachments == null ? List.of() : attachments.stream().map(AttachmentUrls::of).filter(Objects::nonNull).toList();
    }
}
