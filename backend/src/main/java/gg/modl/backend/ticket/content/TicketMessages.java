package gg.modl.backend.ticket.content;

import gg.modl.backend.database.EntityIds;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.data.TicketNote;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.dto.request.AddNoteRequest;
import gg.modl.backend.ticket.dto.request.AddReplyRequest;
import gg.modl.backend.ticket.media.VisitorUploadFolders;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TicketMessages {
    public static final String SYSTEM_TYPE = "system";
    private static final String STAFF_TYPE = "staff";
    private static final String LEGACY_STAFF_CLOSE_TYPE = "reply";
    private static final String PLAYER_TYPE = "user";
    private static final String SYSTEM_AUTHOR = "System";
    private static final String EXTERNAL_REPLAY_PREFIX = "Replay: ";

    private final TicketContentService contentService;

    public TicketReply staffReply(AddReplyRequest request, Instant now) {
        return staffReply(request.author(), request.content(), request.action(), request.attachments(), now);
    }

    public TicketReply staffReply(TicketAuthor author, String content, @Nullable String action,
                                  @Nullable List<Object> attachments, Instant now) {
        return TicketReply.builder()
            .id(EntityIds.next())
            .name(author.name())
            .authorId(author.staffId())
            .content(content)
            .type(STAFF_TYPE)
            .created(now)
            .staff(true)
            .action(action)
            .attachments(attachments != null ? attachments : new ArrayList<>())
            .build();
    }

    public TicketReply playerReply(@Nullable String name, String content, @Nullable List<Object> attachments,
                                   VisitorUploadFolders folders, Instant now) {
        TicketInputLimits.requireMessage("content", content);
        TicketInputLimits.requireAttachments(attachments);
        return TicketReply.builder()
            .id(EntityIds.next())
            .name(name)
            .content(content)
            .type(PLAYER_TYPE)
            .created(now)
            .staff(false)
            .attachments(contentService.visitorAttachments(attachments, folders))
            .build();
    }

    public TicketNote requestedNote(AddNoteRequest request, TicketAuthor author, Instant now) {
        TicketInputLimits.requireNote(request.text());
        return TicketNote.builder()
            .text(request.text())
            .issuerName(author.name())
            .issuerId(author.staffId())
            .attachments(contentService.normalizeAttachments(request.attachments()))
            .date(now)
            .build();
    }

    public static TicketNote externalReplayNote(String link, Instant now) {
        return TicketNote.builder()
            .text(EXTERNAL_REPLAY_PREFIX + link)
            .date(now)
            .build();
    }

    public static @Nullable String storedType(boolean staff, @Nullable String type) {
        return staff && LEGACY_STAFF_CLOSE_TYPE.equals(type) ? STAFF_TYPE : type;
    }

    public static TicketReply systemReply(@Nullable TicketAuthor author, String content, String action, Instant now) {
        return TicketReply.builder()
            .id(EntityIds.next())
            .name(author != null ? author.name() : SYSTEM_AUTHOR)
            .authorId(author != null ? author.staffId() : null)
            .content(content)
            .type(SYSTEM_TYPE)
            .created(now)
            .staff(true)
            .action(action)
            .build();
    }
}
