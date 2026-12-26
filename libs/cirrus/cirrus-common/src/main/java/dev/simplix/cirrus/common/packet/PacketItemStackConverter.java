package dev.simplix.cirrus.common.packet;

import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemLore;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemProfile;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.nbt.NBT;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.nbt.NBTInt;
import com.github.retrooper.packetevents.protocol.nbt.NBTList;
import com.github.retrooper.packetevents.protocol.nbt.NBTShort;
import com.github.retrooper.packetevents.protocol.nbt.NBTString;
import com.github.retrooper.packetevents.protocol.nbt.NBTType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.util.adventure.AdventureSerializer;
import dev.simplix.cirrus.common.util.ComponentHelper;
import dev.simplix.cirrus.item.CirrusBaseItemStack;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.text.CirrusChatElement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;
import net.kyori.adventure.text.Component;

@Slf4j
@UtilityClass
public class PacketItemStackConverter {

    static final int MAX_LORE_LINES = 256;

    private static final String LEGACY_ENCHANTMENTS_TAG = "ench";
    private static final String ENCHANTMENTS_TAG = "Enchantments";
    private static final String HIDE_FLAGS_TAG = "HideFlags";
    private static final short LEGACY_GLINT_ENCHANTMENT_ID = 1;
    private static final String GLINT_ENCHANTMENT = "minecraft:efficiency";
    private static final int HIDE_ENCHANTMENTS_FLAG = 1;

    public ItemStack toPacketEventsItemStack(CirrusBaseItemStack cirrusItem, int protocolVersion) {
        CirrusItemType cirrusType = cirrusItem.itemType();
        ClientVersion clientVersion = ClientVersion.getById(protocolVersion);

        ItemStack.Builder builder = LegacyItemMapping.resolve(cirrusType.identifier(), clientVersion, log::warn)
                .amount(cirrusItem.amount());

        boolean useComponents = !clientVersion.isOlderThan(ClientVersion.V_1_20_5);

        CirrusChatElement displayName = cirrusItem.displayName();
        List<CirrusChatElement> lore = shownLore(cirrusItem.lore());

        if (useComponents) {
            if (displayName != null && !displayName.isEmpty()) {
                Component nameComponent = ComponentHelper.removeItalic(displayName.asComponent());
                builder.component(ComponentTypes.CUSTOM_NAME, nameComponent);
            }

            if (lore != null && !lore.isEmpty()) {
                List<Component> loreComponents = lore.stream()
                    .map(element -> ComponentHelper.removeItalic(element.asComponent()))
                    .collect(Collectors.toList());
                builder.component(ComponentTypes.LORE, new ItemLore(loreComponents));
            }
        } else {
            boolean pre113 = clientVersion.isOlderThan(ClientVersion.V_1_13);
            AdventureSerializer serializer = AdventureSerializer.serializer(clientVersion);
            NBTCompound display = new NBTCompound();

            if (displayName != null && !displayName.isEmpty()) {
                Component nameComponent = ComponentHelper.removeItalic(displayName.asComponent());
                display.setTag("Name", new NBTString(pre113 ? serializer.asLegacy(nameComponent) : serializer.asJson(nameComponent)));
            }

            if (lore != null && !lore.isEmpty()) {
                NBTList<NBTString> loreList = NBTList.createStringList();
                for (CirrusChatElement element : lore) {
                    Component loreComponent = ComponentHelper.removeItalic(element.asComponent());
                    loreList.addTag(new NBTString(pre113 ? serializer.asLegacy(loreComponent) : serializer.asJson(loreComponent)));
                }
                display.setTag("Lore", loreList);
            }

            if (!display.getTags().isEmpty()) {
                builder.nbt("display", display);
            }
        }

        NBTCompound nbtData = cirrusItem.nbtData();
        if (nbtData != null && !nbtData.getTags().isEmpty()) {
            if (useComponents) {
                NBT skullOwnerRaw = nbtData.getTags().get("SkullOwner");
                if (skullOwnerRaw instanceof NBTCompound) {
                    NBTCompound skullOwner = (NBTCompound) skullOwnerRaw;
                    ItemProfile profile = extractProfile(skullOwner);
                    if (profile != null) {
                        builder.component(ComponentTypes.PROFILE, profile);
                    }
                }
                builder.component(ComponentTypes.CUSTOM_DATA, nbtData);
            } else {
                for (Map.Entry<String, NBT> entry : nbtData.getTags().entrySet()) {
                    builder.nbt(entry.getKey(), entry.getValue());
                }
            }
        }

        if (cirrusItem.glint()) {
            addGlint(builder, clientVersion);
        }

        return builder.build();
    }

    private List<CirrusChatElement> shownLore(List<CirrusChatElement> lore) {
        return lore == null || lore.size() <= MAX_LORE_LINES ? lore : lore.subList(0, MAX_LORE_LINES);
    }

    private void addGlint(ItemStack.Builder builder, ClientVersion clientVersion) {
        if (!clientVersion.isOlderThan(ClientVersion.V_1_20_5)) {
            builder.component(ComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
            return;
        }
        NBTCompound enchantment = new NBTCompound();
        enchantment.setTag("lvl", new NBTShort((short) 1));
        NBTList<NBTCompound> enchantments = new NBTList<>(NBTType.COMPOUND);
        enchantments.addTag(enchantment);
        if (clientVersion.isOlderThan(ClientVersion.V_1_13)) {
            enchantment.setTag("id", new NBTShort(LEGACY_GLINT_ENCHANTMENT_ID));
            builder.nbt(LEGACY_ENCHANTMENTS_TAG, enchantments);
        } else {
            enchantment.setTag("id", new NBTString(GLINT_ENCHANTMENT));
            builder.nbt(ENCHANTMENTS_TAG, enchantments);
        }
        builder.nbt(HIDE_FLAGS_TAG, new NBTInt(HIDE_ENCHANTMENTS_FLAG));
    }

    private ItemProfile extractProfile(NBTCompound skullOwner) {
        try {
            List<ItemProfile.Property> properties = new ArrayList<>();

            NBT propertiesRaw = skullOwner.getTags().get("Properties");
            if (propertiesRaw instanceof NBTCompound) {
                NBTCompound propertiesCompound = (NBTCompound) propertiesRaw;
                NBT texturesRaw = propertiesCompound.getTags().get("textures");
                if (texturesRaw instanceof NBTList<?>) {
                    NBTList<?> texturesList = (NBTList<?>) texturesRaw;
                    for (Object entry : texturesList.getTags()) {
                        if (entry instanceof NBTCompound) {
                            NBTCompound textureEntry = (NBTCompound) entry;
                            NBT valueRaw = textureEntry.getTags().get("Value");
                            String value = valueRaw instanceof NBTString ? ((NBTString) valueRaw).getValue() : null;
                            NBT sigRaw = textureEntry.getTags().get("Signature");
                            String signature = sigRaw instanceof NBTString ? ((NBTString) sigRaw).getValue() : null;
                            if (value != null) {
                                properties.add(new ItemProfile.Property("textures", value, signature));
                            }
                        }
                    }
                }
            }

            if (properties.isEmpty()) {
                return null;
            }

            return new ItemProfile(null, null, properties);
        } catch (Exception e) {
            log.warn("Failed to extract profile from SkullOwner NBT", e);
            return null;
        }
    }
}
