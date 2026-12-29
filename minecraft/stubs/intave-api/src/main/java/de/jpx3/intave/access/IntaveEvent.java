package de.jpx3.intave.access;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

public abstract class IntaveEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    protected IntaveEvent() {
        super(true);
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }
}
