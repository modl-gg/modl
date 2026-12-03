package de.jpx3.intave.access.check.event;

import de.jpx3.intave.access.IntaveEvent;
import org.bukkit.entity.Player;

public final class IntaveViolationEvent extends IntaveEvent {
    private final Player player;
    private final String checkName;
    private final String message;
    private final Reaction reaction;

    public IntaveViolationEvent(Player player, String checkName, String message, Reaction reaction) {
        this.player = player;
        this.checkName = checkName;
        this.message = message;
        this.reaction = reaction;
    }

    public Player player() {
        return player;
    }

    public String checkName() {
        return checkName;
    }

    public String message() {
        return message;
    }

    public Reaction reaction() {
        return reaction;
    }

    public enum Reaction {
        IGNORE,
        INTERRUPT
    }
}
