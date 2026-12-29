package gg.modl.update.plugin;

public final class PluginStart {
    public enum Event {
        NOTHING_PENDING,
        WAITING,
        UPDATED,
        KEEPS_STOPPING,
        RETURNED,
        PUT_BACK,
        REPLACED_BY_HAND
    }

    private final Event event;
    private final PluginUpdateRecord record;

    PluginStart(Event event, PluginUpdateRecord record) {
        this.event = event;
        this.record = record;
    }

    public Event event() {
        return event;
    }

    public PluginUpdateRecord record() {
        return record;
    }
}
