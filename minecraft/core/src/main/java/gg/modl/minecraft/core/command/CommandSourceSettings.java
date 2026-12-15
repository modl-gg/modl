package gg.modl.minecraft.core.command;

import lombok.Value;

@Value
public class CommandSourceSettings {
    public static final CommandSourceSettings NONE = new CommandSourceSettings(false, false);

    boolean commandBlocks;
    boolean executeAs;
}
