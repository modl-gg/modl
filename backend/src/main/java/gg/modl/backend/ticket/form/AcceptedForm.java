package gg.modl.backend.ticket.form;

import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public record AcceptedForm(@Nullable Map<String, Object> answers, String message, List<Object> attachments) {
    public static AcceptedForm unfinished(@Nullable Map<String, Object> answers, List<Object> attachments) {
        return new AcceptedForm(answers, "", attachments);
    }
}
