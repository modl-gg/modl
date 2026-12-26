package gg.modl.backend.screening.probe;

import gg.modl.backend.ai.capability.CapabilityProbeGate;
import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.screening.protocol.ScreeningCall;
import gg.modl.backend.screening.settings.ScreeningConnection;
import gg.modl.backend.screening.settings.ScreeningSettingsService;
import gg.modl.backend.screening.usage.ScreeningUsage;
import java.time.Duration;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class ScreeningProbeService {
    static final Duration PROBE_DEADLINE = Duration.ofSeconds(45);

    private final ScreeningSettingsService settings;
    private final ScreeningCall call;
    private final ScreeningUsage usage;
    private final AiConnectScopes scopes;
    private final CapabilityProbeGate gate = new CapabilityProbeGate();

    public ScreeningProbeService(ScreeningSettingsService settings, ScreeningCall call, ScreeningUsage usage,
                                 AiConnectScopes scopes) {
        this.settings = settings;
        this.call = call;
        this.usage = usage;
        this.scopes = scopes;
    }

    public ScreeningProbeResult test(ScreeningConnection connection) {
        Optional<CapabilityProbeGate.Entry> entry = gate.tryEnter();
        if (entry.isEmpty()) {
            return new ScreeningProbeResult(false, AiFailureKind.BUSY, Duration.ZERO, null);
        }
        long started = System.nanoTime();
        try (CapabilityProbeGate.Entry ignored = entry.get()) {
            call.probe(connection, AiDeadline.after(PROBE_DEADLINE));
            Optional<AiResolvedScope> scope = scopes.latest(connection.baseUrl());
            if (settings.recordVerified(connection, scope)) {
                usage.connectionVerified();
            }
            return new ScreeningProbeResult(true, null, elapsed(started), scope.orElse(null));
        } catch (AiCallFailedException failure) {
            return new ScreeningProbeResult(false, failure.failure().kind(), elapsed(started),
                scopes.latest(connection.baseUrl()).orElse(null));
        }
    }

    private static Duration elapsed(long started) {
        return Duration.ofNanos(System.nanoTime() - started);
    }
}
