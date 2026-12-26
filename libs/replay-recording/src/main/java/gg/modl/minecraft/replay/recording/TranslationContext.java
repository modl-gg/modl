package gg.modl.minecraft.replay.recording;

import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.entity.type.EntityType;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.potion.PotionType;
import lombok.Getter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Getter
final class TranslationContext {
    private final ServerVersion serverVersion;
    private final ClientVersion version;
    private final NameTable names;
    private final ItemConverter items;
    private final MetadataTranslator metadata;
    private final int playerType;

    TranslationContext(ServerVersion serverVersion, NameTable names) {
        this.serverVersion = serverVersion;
        this.version = serverVersion.toClientVersion();
        this.names = names;
        this.items = new ItemConverter(names, serverVersion);
        this.metadata = new MetadataTranslator(items, serverVersion);
        this.playerType = names.intern(EntityTypes.PLAYER.getName().toString());
    }

    int typeName(EntityType type) {
        return names.id(type, () -> type.getName().toString());
    }

    ModelEffect effect(PotionType type, int amplifier, int durationTicks, boolean ambient, boolean visible) {
        return new ModelEffect(effectName(type), amplifier, durationTicks, ambient, !visible);
    }

    int effectName(PotionType type) {
        return names.id(type, () -> type.getName().toString());
    }

    List<SlotItem> inventory(Map<Integer, ItemStack> menuSlots) {
        List<SlotItem> slots = new ArrayList<>(menuSlots.size());
        for (Map.Entry<Integer, ItemStack> entry : new TreeMap<>(menuSlots).entrySet()) {
            ModelItem item = items.convert(entry.getValue());
            if (item != null) slots.add(new SlotItem(entry.getKey(), item));
        }
        return slots;
    }

    static boolean isLiving(EntityType type) {
        return type.isInstanceOf(EntityTypes.LIVINGENTITY);
    }

    static boolean isPlayer(EntityType type) {
        return type.isInstanceOf(EntityTypes.PLAYER);
    }
}
