package gg.modl.backend.email;

import jakarta.mail.MessagingException;
import java.io.UnsupportedEncodingException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class AsyncEmailDispatcher {
    private final EmailSender emailSender;
    private final ConsoleEmailSender consoleEmailSender;
    private final Executor emailExecutor;

    public AsyncEmailDispatcher(EmailSender emailSender, ConsoleEmailSender consoleEmailSender,
                                @Qualifier("emailTaskExecutor") Executor emailExecutor) {
        this.emailSender = emailSender;
        this.consoleEmailSender = consoleEmailSender;
        this.emailExecutor = emailExecutor;
    }

    public void dispatch(EmailMessage message) {
        try {
            emailExecutor.execute(() -> send(message));
        } catch (RejectedExecutionException rejected) {
            boolean onTheConsole = consoleEmailSender.send(message);
            log.warn("Could not email {}: the email queue is full. {}",
                EmailAddressUtil.mask(message.to()), ConsoleEmailSender.outcome(onTheConsole));
        }
    }

    private void send(EmailMessage message) {
        try {
            emailSender.send(message);
        } catch (MessagingException | MailException e) {
            log.error("Failed to send email to {}: {}", EmailAddressUtil.mask(message.to()), MailFailures.detailFor(e, message));
        } catch (UnsupportedEncodingException | RuntimeException e) {
            log.error("Failed to send email to {}", EmailAddressUtil.mask(message.to()), e);
        }
    }
}
