package gg.modl.backend.ticket.form;

import java.util.Arrays;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public enum FieldType {
    TEXT("text"),
    TEXTAREA("textarea"),
    DROPDOWN("dropdown"),
    MULTIPLE_CHOICE("multiple_choice"),
    CHECKBOX("checkbox"),
    CHECKBOXES("checkboxes"),
    FILE_UPLOAD("file_upload"),
    DESCRIPTION("description");

    private final String id;

    FieldType(String id) {
        this.id = id;
    }

    public static Optional<FieldType> named(@Nullable String id) {
        return Arrays.stream(values()).filter(type -> type.id.equals(id)).findFirst();
    }

    static FieldType drawnFor(@Nullable String id) {
        return named(id).orElse(TEXT);
    }
}
