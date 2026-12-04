package dev.simplix.cirrus.item;

import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import dev.simplix.cirrus.text.CirrusChatElement;
import java.util.List;
import org.jspecify.annotations.Nullable;
import lombok.NonNull;

public interface CirrusBaseItemStack {

    @NonNull
    CirrusItemType itemType();

    byte amount();

    short durability();

    @Nullable
    CirrusChatElement displayName();

    @Nullable
    List<CirrusChatElement> lore();

    @Nullable
    NBTCompound nbtData();

    boolean glint();
}
