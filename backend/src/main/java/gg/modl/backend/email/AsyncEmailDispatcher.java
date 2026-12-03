package gg.modl.backend.email;

import jakarta.mail.MessagingException;
import java.io.UnsupportedEncodingException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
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
            log.warn("The email queue is full, so the email to {} goes to the console instead",
                EmailAddressUtil.mask(message.to()));
            consoleEmailSender.send(message);
        }
    }

    private void send(EmailMessage message) {
        try {
            emailSender.send(message);
        } catch (MessagingException | UnsupportedEncodingException | RuntimeException e) {
            log.error("Failed to send email to {}", EmailAddressUtil.mask(message.to()), e);
        }
    }
}
