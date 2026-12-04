package gg.modl.minecraft.spigot.features.reporter.hook;

import gg.modl.minecraft.features.reporter.detection.DetectionSource;
import gg.modl.minecraft.features.reporter.hook.AnticheatAttachment;
import gg.modl.minecraft.features.reporter.hook.AnticheatFlagSink;
import org.jspecify.annotations.Nullable;
import top.polar.api.PolarApi;
import top.polar.api.PolarApiAccessor;
import top.polar.api.event.listener.RegisteredListener;
import top.polar.api.event.listener.repository.EventListenerRepository;
import top.polar.api.exception.PolarNotLoadedException;
import top.polar.api.user.event.DetectionAlertEvent;

final class PolarAttachment {
    private static final DetectionSource SOURCE = DetectionSource.named(PolarHook.NAME);

    private PolarAttachment() {
    }

    static @Nullable AnticheatAttachment attach(AnticheatFlagSink sink) {
        PolarApi polarApi;
        try {
            polarApi = PolarApiAccessor.access().get();
        } catch (PolarNotLoadedException notYet) {
            return null;
        }
        if (polarApi == null) return null;
        EventListenerRepository repository = polarApi.events().repository();
        RegisteredListener<DetectionAlertEvent> registered = repository.registerListener(DetectionAlertEvent.class,
                event -> sink.flag(SOURCE, event.user().uuid(), event.user().username(), event.check().type().name(),
                        event.details()));
        if (registered == null) return null;
        return () -> repository.unregisterListener(registered);
    }
}
