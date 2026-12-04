package gg.modl.backend.email;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class EmailHTMLTemplateTest {
    private static final String SERVER_NAME = "<a href=\"https://evil.example\">Click</a>";
    private static final ValidityPeriod VALIDITY = new ValidityPeriod(Duration.ofHours(24));
    private static final String TICKET_SERVER_NAME = "Tom & Jerry's";
    private static final String TICKET_URL = "https://panel.example.com/ticket/A-1?key=k&x=1";

    @Test
    void serverAndRoleNamesAreTextInEveryMail() {
        String invite = EmailHTMLTemplate.STAFF_INVITE_TEMPLATE.build(SERVER_NAME, "<b>Admin</b>",
            "https://panel.example.com/invite?a=1&b=2", VALIDITY).body();
        String code = EmailHTMLTemplate.USER_CODE.build(SERVER_NAME, "123456", VALIDITY).body();
        String ticketCode = EmailHTMLTemplate.TICKET_VERIFICATION_CODE.build(SERVER_NAME, "123456", VALIDITY).body();
        String changed = EmailHTMLTemplate.EMAIL_CHANGED_NOTICE.build(SERVER_NAME, "n***@example.com").body();

        for (String body : new String[] {invite, code, ticketCode, changed}) {
            assertThat(body).doesNotContain("<a href=\"https://evil.example\">").contains("&lt;a href=");
        }
        assertThat(invite).doesNotContain("<b>Admin</b>").contains("href=\"https://panel.example.com/invite?a=1&amp;b=2\"");
    }

    @Test
    void ticketReplyMailEscapesEveryValueAndKeepsTheSubjectRaw() {
        EmailHTMLTemplate.HTMLEmail reply = EmailHTMLTemplate.TICKET_REPLY_TEMPLATE.build(TICKET_SERVER_NAME,
            "<i>Steve</i>", true, "<u>Support</u>", "A-1", "<script>alert(1)</script>", "<b>Mod</b>",
            "<img src=x onerror=alert(1)>", TICKET_URL);

        assertThat(reply.subject()).isEqualTo("Tom & Jerry's | Someone replied to Ticket #A-1");
        assertThat(reply.body())
            .doesNotContain("<i>Steve</i>", "<u>Support</u>", "<script>", "<b>Mod</b>", "<img src=x")
            .contains("&lt;script&gt;alert(1)&lt;/script&gt;", "&lt;img src=x onerror=alert(1)&gt;", "&lt;b&gt;Mod&lt;/b&gt;")
            .contains("href=\"https://panel.example.com/ticket/A-1?key=k&amp;x=1\"");
    }

    @Test
    void ticketTranscriptMailEscapesEveryEntryAndKeepsTheSubjectRaw() {
        List<EmailHTMLTemplate.TranscriptEntry> entries = List.of(
            new EmailHTMLTemplate.TranscriptEntry("<b>Steve</b>", false, "Mon Jun 15 14:00:00 UTC 2026", "first <script>\nsecond"),
            new EmailHTMLTemplate.TranscriptEntry("Mod", true, "", "answer"));

        EmailHTMLTemplate.HTMLEmail transcript = EmailHTMLTemplate.TICKET_TRANSCRIPT_TEMPLATE.build(TICKET_SERVER_NAME,
            "Steve", "Support", "A-1", "<script>alert(1)</script>", entries, TICKET_URL);

        assertThat(transcript.subject()).isEqualTo("Tom & Jerry's | Ticket #A-1 Transcript");
        assertThat(transcript.body())
            .doesNotContain("<b>Steve</b>", "<script>")
            .contains("&lt;b&gt;Steve&lt;/b&gt;", "first &lt;script&gt;<br>second", "Mod (Staff)",
                "&lt;script&gt;alert(1)&lt;/script&gt;")
            .contains("href=\"https://panel.example.com/ticket/A-1?key=k&amp;x=1\"");
    }
}
