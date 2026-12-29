package gg.modl.minecraft.modded.adapter.mixin;

import net.neoforged.neoforge.server.console.TerminalHandler;

class TerminalConsoleMixinTargetsTest extends TerminalMixinTargets {
    TerminalConsoleMixinTargetsTest() {
        super(TerminalHandler.class, TerminalConsoleMixin.class);
    }
}
