package gg.modl.backend.infrastructure.proto;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import build.buf.protovalidate.exceptions.CompilationException;
import com.google.protobuf.Empty;
import org.junit.jupiter.api.Test;

class ProtoValidationAdviceTest {

    @Test
    void rulesThatCannotRunAreAServerFaultNotAnInvalidArgument() {
        CompilationException broken = new CompilationException("broken rule");
        ProtoValidationAdvice advice = new ProtoValidationAdvice(message -> {
            throw broken;
        });

        assertThatThrownBy(() -> advice.afterBodyRead(Empty.getDefaultInstance(), null, null, null, null))
            .isExactlyInstanceOf(IllegalStateException.class)
            .hasMessageContaining("google.protobuf.Empty")
            .hasCause(broken);
    }
}
