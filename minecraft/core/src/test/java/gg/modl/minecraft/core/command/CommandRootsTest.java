package gg.modl.minecraft.core.command;

import gg.modl.minecraft.core.command.punishment.BanCommand;
import gg.modl.minecraft.core.command.punishment.UnbanCommand;
import gg.modl.minecraft.core.command.staff.HistoryCommand;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class CommandRootsTest {
    @Test
    void readsTheClassLevelRoot() {
        assertArrayEquals(new String[]{"ban"}, CommandRoots.declaredBy(BanCommand.class));
    }

    @Test
    void readsMethodLevelRoots() {
        assertArrayEquals(new String[]{"history"}, CommandRoots.declaredBy(HistoryCommand.class));
    }

    @Test
    void readsTheRootDeclaredOnASubclass() {
        assertArrayEquals(new String[]{"unban"}, CommandRoots.declaredBy(UnbanCommand.class));
    }
}
