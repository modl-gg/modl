package gg.modl.backend.screening.probe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.capability.UsageUnit;
import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.screening.protocol.ScreeningCall;
import gg.modl.backend.screening.settings.ScreeningCatalog;
import gg.modl.backend.screening.settings.ScreeningConnection;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.screening.settings.ScreeningSettingsService;
import gg.modl.backend.screening.settings.ScreeningSettingsStore;
import gg.modl.backend.screening.usage.ScreeningUsage;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import java.nio.file.Path;
import java.time.Clock;
import java.util.function.Consumer;
import org.junit.jupiter.api.io.TempDir;

class ScreeningProbeServiceTest {
    private static final UsageUnit.ScreenedLines ONE_LINE = new UsageUnit.ScreenedLines(1, 10, 1);
    private static final ScreeningConnection CONNECTION = new ScreeningConnection(ScreeningKind.MODERATION_API,
        ScreeningCatalog.MODERATION_BASE_URL, "sk-moderation-key", ScreeningCatalog.MODERATION_MODEL);

    private final ScreeningSettingsService settings = mock(ScreeningSettingsService.class);
    private final ScreeningCall call = mock(ScreeningCall.class);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aPassingTestOfTheActiveConnectionLiftsThePause(DialectTarget target) {
        whilePaused(target, usage -> {
            answers();
            when(settings.recordVerified(any(), any())).thenReturn(true);

            assertThat(probe(usage).test(CONNECTION).success()).isTrue();

            assertThat(usage.admit(ONE_LINE).granted()).isPresent();
        });
    }

    @SqlContractTest
    void aPassingTestOfAnotherConnectionKeepsThePause(DialectTarget target) {
        whilePaused(target, usage -> {
            answers();
            when(settings.recordVerified(any(), any())).thenReturn(false);

            assertThat(probe(usage).test(CONNECTION).success()).isTrue();

            assertThat(usage.admit(ONE_LINE).paused()).isTrue();
        });
    }

    @SqlContractTest
    void aFailingTestKeepsThePause(DialectTarget target) {
        whilePaused(target, usage -> {
            fails();

            assertThat(probe(usage).test(CONNECTION).failure()).isEqualTo(AiFailureKind.AUTH);

            assertThat(usage.admit(ONE_LINE).paused()).isTrue();
        });
    }

    private ScreeningProbeService probe(ScreeningUsage usage) {
        return new ScreeningProbeService(settings, call, usage, new AiConnectScopes());
    }

    private void whilePaused(DialectTarget target, Consumer<ScreeningUsage> test) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory)) {
            ScreeningUsage usage = new ScreeningUsage(kit.documents(), kit.unitOfWork(),
                new ScreeningSettingsStore(kit.documents(), kit.unitOfWork()), Clock.systemUTC());
            try (var admitted = usage.admit(ONE_LINE).granted().orElseThrow()) {
                admitted.failed(AiFailureKind.AUTH, ONE_LINE);
            }
            assertThat(usage.admit(ONE_LINE).paused()).isTrue();
            test.accept(usage);
        }
    }

    private void answers() {
        try {
            doNothing().when(call).probe(any(), any());
        } catch (AiCallFailedException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private void fails() {
        try {
            doThrow(new AiCallFailedException(AiFailureKind.AUTH)).when(call).probe(any(), any());
        } catch (AiCallFailedException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
