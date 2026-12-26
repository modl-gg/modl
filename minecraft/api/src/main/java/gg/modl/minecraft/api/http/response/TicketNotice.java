package gg.modl.minecraft.api.http.response;

import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
public class TicketNotice {
    String ticketId;
    @Nullable String ticketUrl;
    @Nullable String replyAuthor;
}
