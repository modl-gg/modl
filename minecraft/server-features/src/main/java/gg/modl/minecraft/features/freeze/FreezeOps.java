package gg.modl.minecraft.features.freeze;

import gg.modl.minecraft.core.text.ChatText;
import java.util.UUID;

public interface FreezeOps {
    void sendMessage(UUID uuid, ChatText message);

    void onFrozen(UUID target);

    void onUnfrozen(UUID target);
}
