package gg.modl.backend.settings.acknowledgement;

import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public enum AcknowledgementSubject {
    NONE(null),
    PROVIDER(Pattern.compile("[a-z0-9-]{1,64}")),
    HOST(Pattern.compile("[A-Za-z0-9.:\\-\\[\\]]{1,253}"));

    @Nullable
    private final Pattern form;

    AcknowledgementSubject(@Nullable Pattern form) {
        this.form = form;
    }

    public boolean accepts(@Nullable String subject) {
        if (form == null) {
            return subject == null;
        }
        return subject != null && form.matcher(subject).matches();
    }
}
