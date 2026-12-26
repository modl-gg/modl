package gg.modl.backend.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class EmailHTMLTemplateTest {
    private static final String SERVER_NAME = "<a href=\"https://evil.example\">Click</a>";
    private static final ValidityPeriod VALIDITY = new ValidityPeriod(Duration.ofHours(24));
    private static final String FOOTER = "This is an automated message. Please do not reply to this email.";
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

    static Stream<Arguments> codeMails() {
        return Stream.of(
            arguments(EmailHTMLTemplate.USER_CODE, "Login Code", "Login Verification Code",
                "Your login verification code for <strong>%s</strong> is:"),
            arguments(EmailHTMLTemplate.EMAIL_CHANGE_CODE, "Confirm your new email", "Confirm Your New Email",
                "Use this code to confirm your new email address for <strong>%s</strong>:"),
            arguments(EmailHTMLTemplate.EMAIL_CHANGE_APPROVAL_CODE, "Approve an email change", "Approve An Email Change",
                "Someone signed in to your <strong>%s</strong> account asked to move it to a new email address."),
            arguments(EmailHTMLTemplate.SIGN_IN_METHOD_CONFIRMATION_CODE, "Confirm a new sign-in method", "Confirm A New Sign-In Method",
                "Someone signed in to your <strong>%s</strong> account asked to add a sign-in method"),
            arguments(EmailHTMLTemplate.TICKET_VERIFICATION_CODE, "Ticket Verification Code", "Ticket Verification Code",
                "Your ticket verification code for <strong>%s</strong> is:"));
    }

    @ParameterizedTest
    @MethodSource("codeMails")
    void everyCodeMailShowsItsHeadingTheCodeAndItsValidity(EmailHTMLTemplate.CodeTemplate template, String subject, String heading,
                                                             String lead) {
        EmailHTMLTemplate.HTMLEmail mail = template.build(TICKET_SERVER_NAME, "123456", VALIDITY);

        assertThat(mail.subject()).isEqualTo("Tom & Jerry's | " + subject);
        assertThat(mail.body())
            .contains(">" + heading + "</h2>", lead.formatted("Tom &amp; Jerry&#39;s"), ">123456</h3>",
                "This code will expire in " + VALIDITY.describe() + ".", FOOTER)
            .doesNotContain("%s");
    }

    static Stream<Arguments> otherMails() {
        return Stream.of(
            arguments(EmailHTMLTemplate.EMAIL_CHANGED_NOTICE.build("Server", "n***@example.com"),
                "Server | Your email address was changed", "Email Address Changed"),
            arguments(EmailHTMLTemplate.STAFF_INVITE_TEMPLATE.build("Server", "Admin", TICKET_URL, VALIDITY),
                "Server | Staff Invitation", "Team Invitation"),
            arguments(EmailHTMLTemplate.TICKET_REPLY_TEMPLATE.build("Server", "Steve", false, "Support", "A-1", "Help", "Alex", "Hi", TICKET_URL),
                "Server | Someone replied to Ticket #A-1", "Ticket Reply Notification"),
            arguments(EmailHTMLTemplate.TICKET_TRANSCRIPT_TEMPLATE.build("Server", "Steve", "Support", "A-1", "Help", List.of(), TICKET_URL),
                "Server | Ticket #A-1 Transcript", "Ticket Closed - Transcript"),
            arguments(EmailHTMLTemplate.MAIL_TEST.build("Server"), "Server | Test email", "Email Delivery Works"));
    }

    @ParameterizedTest
    @MethodSource("otherMails")
    void everyOtherMailSharesTheFrame(EmailHTMLTemplate.HTMLEmail mail, String subject, String heading) {
        assertThat(mail.subject()).isEqualTo(subject);
        assertThat(mail.body()).contains(">" + heading + "</h2>", FOOTER).doesNotContain("%s");
    }

    @Test
    void anInvitationNamesHowLongItIsValid() {
        assertThat(EmailHTMLTemplate.STAFF_INVITE_TEMPLATE.build("Server", "Admin", TICKET_URL, VALIDITY).body())
            .contains("This invitation will expire in " + VALIDITY.describe() + ".");
    }

    @Test
    void theTestMailShowsTheServerNameAsText() {
        assertThat(EmailHTMLTemplate.MAIL_TEST.build(SERVER_NAME).body())
            .doesNotContain("<a href=\"https://evil.example\">").contains("&lt;a href=");
    }
}
