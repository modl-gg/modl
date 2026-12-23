package gg.modl.backend.transcription.probe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.AiProviderCallFactory;
import gg.modl.backend.ai.http.LocalAiServer;
import gg.modl.backend.screening.probe.ScreeningProbeService;
import gg.modl.backend.screening.protocol.ScreeningCall;
import gg.modl.backend.screening.settings.ScreeningConnection;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.screening.settings.ScreeningSettingsService;
import gg.modl.backend.transcription.TranscriptionFixtures;
import gg.modl.backend.transcription.audio.OpusToWav;
import gg.modl.backend.transcription.audio.TranscriptionAudioPreparer;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class TranscriptionKeyLoggingTest {
    private static final String KEY = "gsk-never-logged-4815162342";
    private static final Map<String, Level> LEVELS = Map.of("gg.modl.backend", Level.TRACE, "org.apache.hc", Level.DEBUG,
        "org.apache.hc.client5.http.wire", Level.OFF, "org.apache.hc.client5.http.headers", Level.OFF);

    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final Map<String, Level> previous = new HashMap<>();
    private final AiConnectScopes scopes = new AiConnectScopes();
    private final OpusToWav decoder = new OpusToWav();

    @BeforeEach
    void capture() {
        appender.start();
        LEVELS.forEach((name, level) -> {
            Logger logger = (Logger) LoggerFactory.getLogger(name);
            previous.put(name, logger.getLevel());
            logger.setLevel(level);
        });
        ((Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME)).addAppender(appender);
    }

    @AfterEach
    void release() {
        ((Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME)).detachAppender(appender);
        previous.forEach((name, level) -> ((Logger) LoggerFactory.getLogger(name)).setLevel(level));
        decoder.destroy();
    }

    @Test
    void noLogLineOrExceptionCarriesTheKey() throws Exception {
        TranscriptionProbeService transcription = new TranscriptionProbeService(mock(TranscriptionSettingsService.class),
            TranscriptionFixtures.clients(scopes), new TranscriptionAudioPreparer(decoder), new TranscriptionProbeSample(), scopes);
        ScreeningProbeService screening = new ScreeningProbeService(mock(ScreeningSettingsService.class),
            new ScreeningCall(AiProviderCallFactory.local(scopes)), scopes);
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/audio/transcriptions", 401, "{\"error\":{\"message\":\"Invalid key " + KEY + "\"}}");
            server.json("/v1/listen", 500, "{\"err_msg\":\"boom\"}");
            server.json("/v1/moderations", 429, "{\"error\":{\"message\":\"slow down\"}}");

            for (String provider : List.of("groq", "deepgram")) {
                transcription.test(TranscriptionFixtures.connection(provider, server, KEY, "model-a", List.of()));
            }
            screening.test(new ScreeningConnection(ScreeningKind.MODERATION_API, URI.create(server.baseUrl() + "/v1"), KEY,
                "omni-moderation-latest"));
        }

        assertThat(appender.list).allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain(KEY);
            if (event.getThrowableProxy() != null) {
                assertThat(ThrowableProxyUtil.asString(event.getThrowableProxy())).doesNotContain(KEY);
            }
        });
    }
}
