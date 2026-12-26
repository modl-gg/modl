package gg.modl.backend.email;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ConsoleEmailSender {
    private final OperatorNotice operatorNotice;

    public boolean send(EmailMessage message) {
        Optional<String> text = message.consoleNoticeText();
        text.ifPresentOrElse(
            notice -> operatorNotice.publish("{}", notice),
            () -> log.debug("The email \"{}\" to {} has no console text and was dropped",
                message.subject(), EmailAddressUtil.mask(message.to())));
        return text.isPresent();
    }

    static String outcome(boolean onTheConsole) {
        return onTheConsole ? "The text is in the console." : "The email was dropped.";
    }
}
