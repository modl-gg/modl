package gg.modl.backend.realtime.dispatch;

public interface RealtimeEventDispatcher {
    void publish(RealtimeOutboundEvent event);
}
