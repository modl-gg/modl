package gg.modl.minecraft.core.impl.menus.base;

import dev.simplix.cirrus.menus.SimpleMenu;
import gg.modl.minecraft.core.impl.menus.util.CirrusText;
import gg.modl.minecraft.core.text.ChatText;

public abstract class TitledMenu extends SimpleMenu {

    protected final void title(ChatText title) {
        title(CirrusText.legacy(title));
    }
}
