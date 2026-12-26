package gg.modl.backend.network;

import build.buf.protovalidate.Validator;
import build.buf.protovalidate.ValidatorFactory;
import build.buf.protovalidate.exceptions.ValidationException;
import com.google.protobuf.Message;
import lombok.extern.slf4j.Slf4j;

@Slf4j
final class MessageRules {
    private final Validator validator = ValidatorFactory.newBuilder().build();

    boolean accepts(Message message) {
        try {
            return validator.validate(message).isSuccess();
        } catch (ValidationException invalidRules) {
            log.warn("Could not validate a {} from a network connection", message.getDescriptorForType().getName(), invalidRules);
            return false;
        }
    }
}
