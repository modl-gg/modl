package gg.modl.backend.infrastructure.exception;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.stream.Stream;
import org.apache.catalina.connector.ClientAbortException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

class GlobalExceptionHandlerDisconnectTest {
    private final Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final ListAppender<ILoggingEvent> logged = new ListAppender<>();
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler(new ProtobufErrorResponseWriter());
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/panel/replays/r1/file");

    @BeforeEach
    void listen() {
        logged.start();
        logger.addAppender(logged);
    }

    @AfterEach
    void stopListening() {
        logger.detachAppender(logged);
    }

    @ParameterizedTest
    @MethodSource("disconnects")
    void aClientThatLeftGetsNoAnswerAndCausesNoWarning(Exception disconnect) {
        assertThat(handler.handleGenericException(disconnect, request)).isNull();
        assertThat(logged.list).allMatch(event -> !event.getLevel().isGreaterOrEqual(Level.INFO));
    }

    @Test
    void aBrokenConnectionToAnotherServiceIsStillAnError() {
        ResponseEntity<?> response = handler.handleGenericException(new IOException("Broken pipe"), request);

        assertThat(response).isNotNull();
        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(logged.list).anyMatch(event -> event.getLevel() == Level.ERROR);
    }

    private static Stream<Exception> disconnects() {
        IOException brokenPipe = new IOException("Broken pipe");
        return Stream.of(
            new ClientAbortException(brokenPipe),
            new AsyncRequestNotUsableException("The response is not usable"),
            new UncheckedIOException(new ClientAbortException(brokenPipe)));
    }
}
