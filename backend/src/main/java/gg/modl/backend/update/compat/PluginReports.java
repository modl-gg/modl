package gg.modl.backend.update.compat;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.instance.ServerLimits;
import gg.modl.update.plugin.PluginUpdateReport;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PluginReports {
    static final int CAPACITY = ServerLimits.MAX_REMEMBERED_SERVERS;
    static final Duration EXPIRY = Duration.ofMinutes(10);

    private final Clock clock;
    private final Map<Boot, Heard> heard = new LinkedHashMap<>();

    void heardFrom(PluginCaller caller) {
        String bootId = caller.identity().bootId();
        PluginUpdateReport report = bootId == null || caller.credential().isMemberOnly() ? null : caller.update();
        if (bootId != null && report != null) {
            keep(new Boot(caller.credential().keyIdentity(), bootId), report);
        }
    }

    private synchronized void keep(Boot boot, PluginUpdateReport report) {
        heard.remove(boot);
        if (heard.size() >= CAPACITY) {
            heard.remove(heard.keySet().iterator().next());
        }
        heard.put(boot, new Heard(report, clock.instant()));
    }

    public synchronized Optional<PluginUpdateReport> of(MinecraftCredential credential, String bootId) {
        Heard last = heard.get(new Boot(credential.keyIdentity(), bootId));
        return last == null || last.at().isBefore(clock.instant().minus(EXPIRY)) ? Optional.empty() : Optional.of(last.report());
    }

    private record Boot(String key, String bootId) {
    }

    private record Heard(PluginUpdateReport report, Instant at) {
    }
}
