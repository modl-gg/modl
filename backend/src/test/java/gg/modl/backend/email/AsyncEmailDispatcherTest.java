package gg.modl.backend.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.mail.MailSendException;

@ExtendWith(OutputCaptureExtension.class)
class AsyncEmailDispatcherTest {
    private static final EmailMessage LOGIN_CODE = new EmailMessage("staff@example.com", "Login", "<p>123456</p>",
        "Login code for staff@example.com: 123456 (valid 10 minutes)");
    private static final EmailMessage WITHOUT_CONSOLE_TEXT = new EmailMessage("staff@example.com", "Reply", "<p>Hi</p>", null);
    private static final Executor REJECTING = task -> {
        throw new TaskRejectedException("full");
    };
    private static final Executor DIRECT = Runnable::run;

    private final EmailSender emailSender = mock(EmailSender.class);
    private final OperatorNotice operatorNotice = mock(OperatorNotice.class);

    @Test
    void aMessageTheFullQueueRefusesIsPrintedOnTheConsole() throws Exception {
        new AsyncEmailDispatcher(emailSender, new ConsoleEmailSender(operatorNotice), REJECTING).dispatch(LOGIN_CODE);

        verify(operatorNotice).publish("{}", LOGIN_CODE.consoleNotice());
        verify(emailSender, never()).send(any());
    }

    @Test
    void theFullQueueWarningSaysWhereTheTextWent(CapturedOutput output) {
        AsyncEmailDispatcher dispatcher = new AsyncEmailDispatcher(emailSender, new ConsoleEmailSender(operatorNotice), REJECTING);

        dispatcher.dispatch(LOGIN_CODE);
        dispatcher.dispatch(WITHOUT_CONSOLE_TEXT);

        assertThat(output.getAll())
            .containsOnlyOnce("the email queue is full. The text is in the console.")
            .containsOnlyOnce("the email queue is full. The email was dropped.");
    }

    @Test
    void aSendFailureIsLoggedWithoutTheRecipientOrATrace(CapturedOutput output) throws Exception {
        doThrow(new MailSendException("550 <staff@example.com> unknown")).when(emailSender).send(LOGIN_CODE);

        new AsyncEmailDispatcher(emailSender, new ConsoleEmailSender(operatorNotice), DIRECT).dispatch(LOGIN_CODE);

        assertThat(output.getAll())
            .contains("Failed to send email to s***@example.com: 550 <s***@example.com> unknown")
            .doesNotContain("staff@example.com", "\tat ");
    }

    @Test
    void anAcceptedMessageIsSentByTheEmailSender() throws Exception {
        new AsyncEmailDispatcher(emailSender, new ConsoleEmailSender(operatorNotice), DIRECT).dispatch(LOGIN_CODE);

        verify(emailSender).send(LOGIN_CODE);
        verifyNoInteractions(operatorNotice);
    }

    @Test
    void aSendFailureIsContainedInTheBackgroundTask() throws Exception {
        doThrow(new MailSendException("Connection refused")).when(emailSender).send(LOGIN_CODE);

        new AsyncEmailDispatcher(emailSender, new ConsoleEmailSender(operatorNotice), DIRECT).dispatch(LOGIN_CODE);

        verify(emailSender).send(LOGIN_CODE);
    }
}
