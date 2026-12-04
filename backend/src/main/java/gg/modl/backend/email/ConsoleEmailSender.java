package gg.modl.backend.email;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ConsoleEmailSender {
    private final OperatorNotice operatorNotice;

    public void send(EmailMessage message) {
        message.consoleNoticeText().ifPresentOrElse(
            text -> operatorNotice.publish("{}", text),
            () -> log.debug("Email delivery is not configured; dropped \"{}\" to {}",
                message.subject(), EmailAddressUtil.mask(message.to()))
        );
    }
}
