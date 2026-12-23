package gg.modl.backend.livemoderation.screen;

import gg.modl.backend.screening.settings.ScreeningSettingsListener;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
public class LiveScreeningReset implements ScreeningSettingsListener {
    private final VerdictCache cache;
    private final ApplicationEventPublisher events;

    public LiveScreeningReset(VerdictCache cache, ApplicationEventPublisher events) {
        this.cache = cache;
        this.events = events;
    }

    @Override
    public void screeningConnectionChanged() {
        cache.clear();
        events.publishEvent(new LiveScreeningChanged());
    }
}
