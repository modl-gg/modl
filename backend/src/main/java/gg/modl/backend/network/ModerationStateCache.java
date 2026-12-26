package gg.modl.backend.network;

import gg.modl.proto.modl.v1.ModerationStateEvent;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class ModerationStateCache {
    private final RetiringSources<ModerationSource> sources;

    public ModerationStateCache(Clock clock) {
        this.sources = new RetiringSources<>(clock);
    }

    synchronized Optional<CoreModeration> put(String coreConnectionId, CoreIdentity core, ModerationStateEvent stamped) {
        String instanceId = stamped.getSourceInstanceId();
        CoreModeration earlier = sources.find(instanceId).flatMap(ModerationSource::state).orElse(null);
        return sources.claim(instanceId, core, coreConnectionId, () -> new ModerationSource(earlier)).accept(stamped);
    }

    synchronized List<CoreModeration> current() {
        return statesOf(sources.all());
    }

    synchronized void coreClosed(String coreConnectionId) {
        sources.closed(coreConnectionId);
    }

    synchronized List<CoreModeration> coreJoined(String sourceInstanceId, CoreIdentity core, String coreConnectionId) {
        return retired(sources.joined(sourceInstanceId, core, coreConnectionId));
    }

    synchronized List<CoreModeration> retireDue() {
        return retired(sources.due());
    }

    private static List<CoreModeration> retired(List<ModerationSource> removed) {
        return statesOf(removed).stream().map(CoreModeration::retired).toList();
    }

    private static List<CoreModeration> statesOf(List<ModerationSource> sources) {
        return sources.stream().map(ModerationSource::state).flatMap(Optional::stream).toList();
    }

    private static final class ModerationSource {
        private final PageCollector<ModerationStateEvent> pages = new PageCollector<>();
        private @Nullable CoreModeration latest;

        private ModerationSource(@Nullable CoreModeration earlier) {
            this.latest = earlier;
        }

        private Optional<CoreModeration> state() {
            return Optional.ofNullable(latest);
        }

        private Optional<CoreModeration> accept(ModerationStateEvent page) {
            return pages.accept(page.getEpoch(), page.getRevision(), page.getPage(), page.getPageCount(), page)
                .map(round -> replaceWith(CoreModeration.of(page.getSourceInstanceId(), round)));
        }

        private CoreModeration replaceWith(CoreModeration state) {
            CoreModeration earlier = latest;
            CoreModeration stored = earlier == null ? state : state.replacing(earlier);
            latest = stored;
            return stored;
        }
    }
}
