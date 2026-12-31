package gg.modl.backend.ticket.content;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.ticket.data.TicketReply;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ReplyTextTest {
    private static final List<Object> FILES = List.of(Map.of("fileName", "clip.mp4"), Map.of("fileName", "log.txt"));

    @Test
    void aReplyWithoutAMessageNamesItsFiles() {
        assertThat(ReplyText.orFileNames(TicketReply.builder().content("").attachments(FILES).build())).isEqualTo("clip.mp4, log.txt");
        assertThat(ReplyText.orFileNames(TicketReply.builder().content("look").attachments(FILES).build())).isEqualTo("look");
    }
}
