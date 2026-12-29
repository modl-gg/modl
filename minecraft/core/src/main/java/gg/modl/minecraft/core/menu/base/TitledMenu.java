package gg.modl.minecraft.core.menu.base;

import dev.simplix.cirrus.menus.SimpleMenu;
import gg.modl.minecraft.core.menu.item.CirrusText;
import gg.modl.minecraft.core.text.ChatText;

public abstract class TitledMenu extends SimpleMenu {

    protected final void title(ChatText title) {
        title(CirrusText.legacy(title));
    }
}
