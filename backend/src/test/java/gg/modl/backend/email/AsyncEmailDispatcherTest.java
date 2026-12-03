package gg.modl.backend.email;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.mail.MailSendException;

class AsyncEmailDispatcherTest {
    private static final EmailMessage LOGIN_CODE = new EmailMessage("staff@example.com", "Login", "<p>123456</p>",
        "Login code for staff@example.com: 123456 (valid 10 minutes)");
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
