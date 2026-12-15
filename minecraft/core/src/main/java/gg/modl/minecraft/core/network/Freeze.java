package gg.modl.minecraft.core.network;

import lombok.Value;

import java.util.UUID;

@Value
public class Freeze {
    public static final UUID BY_CONSOLE = new UUID(0, 0);

    UUID staff;
    long frozenAtMillis;
}
