package gg.modl.backend.email;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.web.util.HtmlUtils;

public final class EmailHTMLTemplate {
    public static final CodeTemplate USER_CODE = codeEmail(
        "Login Code",
        "Login Verification Code",
        "Your login verification code for <strong>%s</strong> is:",
        "This code will expire in %s.");

    public static final CodeTemplate EMAIL_CHANGE_CODE = codeEmail(
        "Confirm your new email",
        "Confirm Your New Email",
        "Use this code to confirm your new email address for <strong>%s</strong>:",
        "This code will expire in %s. If you did not request an email change, you can ignore this message and your address will stay the same.");

    public static final CodeTemplate EMAIL_CHANGE_APPROVAL_CODE = codeEmail(
        "Approve an email change",
        "Approve An Email Change",
        "Someone signed in to your <strong>%s</strong> account asked to move it to a new email address. Use this code to approve it:",
        "This code will expire in %s. If you did not ask for this, do not share the code and sign out of your other sessions.");

    public static final CodeTemplate SIGN_IN_METHOD_CONFIRMATION_CODE = codeEmail(
        "Confirm a new sign-in method",
        "Confirm A New Sign-In Method",
        "Someone signed in to your <strong>%s</strong> account asked to add a sign-in method, such as a passkey, a password, an authenticator app, or a Minecraft account. Use this code to confirm it:",
        "This code will expire in %s. If you did not ask for this, do not share the code and sign out of your other sessions.");

    public static final EmailChangedNoticeTemplate EMAIL_CHANGED_NOTICE = (serverName, newEmail) -> new HTMLEmail(
        "%s | Your email address was changed".formatted(serverName),
        frame("Email Address Changed", """
            <p style="color: #555; font-size: 16px;">
              The email address for your <strong>%s</strong> staff account was just changed to <strong>%s</strong>.
            </p>

            <p style="color: #555; font-size: 16px;">
              If you made this change, no action is needed. If you did not, contact your server administrator immediately. Your account security may be at risk.
            </p>
            """.formatted(html(serverName), html(newEmail))));

    public static final StaffInviteTemplate STAFF_INVITE_TEMPLATE = (serverName, staffRole, link, validity) -> new HTMLEmail(
        "%s | Staff Invitation".formatted(serverName),
        frame("Team Invitation", """
            <p style="color: #555; font-size: 16px;">
              You have been invited to join the <strong>%s</strong> team as a <strong>%s</strong>!
            </p>

            <div style="background-color: #f8f9fa; padding: 15px; border-left: 4px solid #28a745; margin: 20px 0;">
              <h4 style="margin: 0 0 10px 0; color: #333;">Welcome to the Team!</h4>
              <p style="margin: 0; color: #555;">Click the button below to accept your invitation and get started.</p>
            </div>

            <div style="text-align: center; margin: 30px 0;">
              <a href="%s" style="background-color: #28a745; color: white; padding: 12px 24px; text-decoration: none; border-radius: 4px; display: inline-block; font-weight: bold;">Accept Invitation</a>
            </div>

            <p style="color: #888; font-size: 14px; margin: 20px 0;">
              This invitation will expire in %s.
            </p>
            """.formatted(html(serverName), html(staffRole), html(link), validity.describe())));

    public static final TicketReplyTemplate TICKET_REPLY_TEMPLATE = (serverName, playerName, isStaffReply, ticketType, ticketId, ticketSubject,
                                                                    replyAuthor, replyContent, ticketUrl) -> new HTMLEmail(
        "%s | Someone replied to Ticket #%s".formatted(serverName, ticketId),
        frame("Ticket Reply Notification", """
            <p style="color: #555; font-size: 16px;">Hello <strong>%s</strong>,</p>

            <p style="color: #555; font-size: 16px;">
              %s has replied to your <strong>%s</strong> ticket:
            </p>

            <div style="background-color: #f8f9fa; padding: 15px; border-left: 4px solid #007bff; margin: 20px 0;">
              <h4 style="margin: 0 0 10px 0; color: #333;">Ticket #%s: %s</h4>
            </div>

            <div style="background-color: #fff; border: 1px solid #e9ecef; border-radius: 4px; padding: 15px; margin: 20px 0;">
              <h5 style="margin: 0 0 10px 0; color: #495057;">Reply from %s:</h5>
              <p style="margin: 0; color: #333; white-space: pre-wrap;">%s</p>
            </div>

            <div style="text-align: center; margin: 30px 0;">
              <a href="%s" style="background-color: #007bff; color: white; padding: 12px 24px; text-decoration: none; border-radius: 4px; display: inline-block; font-weight: bold;">View Ticket & Reply</a>
            </div>
            """.formatted(html(playerName), isStaffReply ? "A staff member" : "Someone", html(ticketType), html(ticketId),
                html(ticketSubject), html(replyAuthor), html(replyContent), html(ticketUrl))));

    public static final TicketTranscriptTemplate TICKET_TRANSCRIPT_TEMPLATE = (serverName, playerName, ticketType, ticketId, ticketSubject,
                                                                              entries, ticketUrl) -> new HTMLEmail(
        "%s | Ticket #%s Transcript".formatted(serverName, ticketId),
        frame("Ticket Closed - Transcript", """
            <p style="color: #555; font-size: 16px;">Hello <strong>%s</strong>,</p>

            <p style="color: #555; font-size: 16px;">
              Your <strong>%s</strong> ticket has been closed. Here is the full transcript:
            </p>

            <div style="background-color: #f8f9fa; padding: 15px; border-left: 4px solid #6c757d; margin: 20px 0;">
              <h4 style="margin: 0 0 5px 0; color: #333;">Ticket #%s: %s</h4>
            </div>

            %s

            <div style="text-align: center; margin: 30px 0;">
              <a href="%s" style="background-color: #007bff; color: white; padding: 12px 24px; text-decoration: none; border-radius: 4px; display: inline-block; font-weight: bold;">View Ticket</a>
            </div>
            """.formatted(html(playerName), html(ticketType), html(ticketId), html(ticketSubject), transcript(entries),
                html(ticketUrl))));

    public static final CodeTemplate TICKET_VERIFICATION_CODE = codeEmail(
        "Ticket Verification Code",
        "Ticket Verification Code",
        "Your ticket verification code for <strong>%s</strong> is:",
        "This code will expire in %s.");

    public static final TestEmailTemplate MAIL_TEST = serverName -> new HTMLEmail(
        "%s | Test email".formatted(serverName),
        frame("Email Delivery Works", """
            <p style="color: #555; font-size: 16px;">
              This test email confirms that <strong>%s</strong> can send email. Login codes, staff invitations, and ticket notifications will now be delivered by email.
            </p>
            """.formatted(html(serverName))));

    private EmailHTMLTemplate() {
    }

    private static CodeTemplate codeEmail(String subject, String heading, String lead, String expiry) {
        return (serverName, code, validity) -> new HTMLEmail(serverName + " | " + subject, frame(heading, """
            <p style="color: #555; font-size: 16px;">
              %s
            </p>

            <div style="background-color: #f8f9fa; padding: 20px; border-left: 4px solid #007bff; margin: 20px 0; text-align: center;">
              <h3 style="margin: 0; color: #333; font-size: 24px; letter-spacing: 3px;">%s</h3>
            </div>

            <p style="color: #888; font-size: 14px; margin: 20px 0;">
              %s
            </p>
            """.formatted(lead.formatted(html(serverName)), code, expiry.formatted(validity.describe()))));
    }

    private static String frame(String heading, String content) {
        return """
            <div style="font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; background-color: #f9f9f9; padding: 20px;">
              <div style="background-color: white; padding: 30px; border-radius: 8px; box-shadow: 0 2px 4px rgba(0,0,0,0.1);">
                <h2 style="color: #333; margin-bottom: 20px;">%s</h2>

            %s
                <div style="border-top: 1px solid #e9ecef; padding-top: 20px; margin-top: 30px;">
                  <p style="color: #6c757d; font-size: 12px; margin: 15px 0 0 0;">
                    This is an automated message. Please do not reply to this email.
                  </p>
                </div>
              </div>
            </div>
            """.formatted(heading, content);
    }

    private static String html(@Nullable String text) {
        return text == null ? "" : HtmlUtils.htmlEscape(text);
    }

    private static String transcript(List<TranscriptEntry> entries) {
        StringBuilder rendered = new StringBuilder();
        for (TranscriptEntry entry : entries) {
            rendered.append("""
                <div style="border: 1px solid #e9ecef; border-radius: 4px; padding: 12px; margin: 10px 0;">
                  <div style="margin-bottom: 8px;">
                    <strong style="color: #333;">%s%s</strong>
                    <span style="color: #888; font-size: 12px; margin-left: 8px;">%s</span>
                  </div>
                  <div style="color: #555; font-size: 14px;">%s</div>
                </div>
                """.formatted(html(entry.author()), entry.staff() ? " (Staff)" : "", html(entry.date()),
                html(entry.content()).replace("\n", "<br>")));
        }
        return rendered.toString();
    }

    public interface CodeTemplate {
        HTMLEmail build(String serverName, String code, ValidityPeriod validity);
    }

    public interface EmailChangedNoticeTemplate {
        HTMLEmail build(String serverName, String newEmail);
    }

    public interface StaffInviteTemplate {
        HTMLEmail build(String serverName, String staffRole, String link, ValidityPeriod validity);
    }

    public interface TicketReplyTemplate {
        HTMLEmail build(String serverName, String playerName, boolean isStaffReply, String ticketType, String ticketId, String ticketSubject, String replyAuthor, String replyContent, String ticketUrl);
    }

    public interface TicketTranscriptTemplate {
        HTMLEmail build(String serverName, String playerName, String ticketType, String ticketId, String ticketSubject, List<TranscriptEntry> entries, String ticketUrl);
    }

    public record TranscriptEntry(String author, boolean staff, String date, String content) {
    }

    public interface TestEmailTemplate {
        HTMLEmail build(String serverName);
    }

    public record HTMLEmail(String subject, String body) {
    }
}
