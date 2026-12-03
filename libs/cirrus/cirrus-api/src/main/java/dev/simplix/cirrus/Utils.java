package dev.simplix.cirrus;

import com.github.retrooper.packetevents.protocol.nbt.NBT;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.nbt.NBTList;
import com.github.retrooper.packetevents.protocol.nbt.NBTString;
import com.github.retrooper.packetevents.protocol.nbt.NBTType;
import dev.simplix.cirrus.menu.CirrusInventoryType;
import lombok.NonNull;
import lombok.experimental.UtilityClass;

@UtilityClass
public class Utils {

    private static final String STEVE_TEXTURE = "ewogICJ0aW1lc3RhbXAiIDogMTU5MTU3NDcyMzc4MywKICAicHJvZmlsZUlkIiA6ICI4NjY3YmE3MWI4NWE0MDA0YWY1NDQ1N2E5NzM0ZWVkNyIsCiAgInByb2ZpbGVOYW1lIiA6ICJTdGV2ZSIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS82ZDNiMDZjMzg1MDRmZmMwMjI5Yjk0OTIxNDdjNjlmY2Y1OWZkMmVkNzg4NWY3ODUwMjE1MmY3N2I0ZDUwZGUxIgogICAgfSwKICAgICJDQVBFIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS85NTNjYWM4Yjc3OWZlNDEzODNlNjc1ZWUyYjg2MDcxYTcxNjU4ZjIxODBmNTZmYmNlOGFhMzE1ZWE3MGUyZWQ2IgogICAgfQogIH0KfQ==";

    public CirrusInventoryType calculateTypeForContent(final int size) {
        return CirrusInventoryType.calculateForContent(size);
    }

    public int calculateSizeForContent(final int size) {
        if (size <= 9) return 9;
        if (size <= 18) return 18;
        if (size <= 27) return 27;
        if (size <= 36) return 36;
        if (size <= 45) return 45;
        return 54;
    }

    public CirrusInventoryType typeOfSize(final int size) {
        return CirrusInventoryType.fromSize(size);
    }

    public int sizeOfType(@NonNull final CirrusInventoryType type) {
        return type.size();
    }

    public static void texture(NBTCompound tag, String textureHash) {
        NBT skullOwnerRaw = tag.getTags().get("SkullOwner");
        NBTCompound skullOwner;
        if (!(skullOwnerRaw instanceof NBTCompound)) {
            skullOwner = new NBTCompound();
        } else {
            skullOwner = (NBTCompound) skullOwnerRaw;
        }

        skullOwner.setTag("Name", new NBTString(textureHash));

        NBT propertiesRaw = skullOwner.getTags().get("Properties");
        NBTCompound properties;
        if (!(propertiesRaw instanceof NBTCompound)) {
            properties = new NBTCompound();
        } else {
            properties = (NBTCompound) propertiesRaw;
        }

        NBTCompound texture = new NBTCompound();
        texture.setTag("Value", new NBTString(textureHash.isEmpty() ? STEVE_TEXTURE : textureHash));

        NBTList<NBTCompound> textures = new NBTList<>(NBTType.COMPOUND);
        textures.addTag(texture);

        properties.setTag("textures", textures);
        skullOwner.setTag("Properties", properties);
        tag.setTag("SkullOwner", skullOwner);
    }
}
