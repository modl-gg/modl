package dev.simplix.cirrus.common.packet;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.nbt.NBTString;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.text.CirrusChatElement;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacketItemStackConverterTest {

    private static final String HEX_RED_NAME = "§#ff5454Warning";

    @BeforeEach
    void setUpPacketEventsApi() {
        PacketEvents.setAPI(new TestPacketEventsApi());
    }

    @AfterEach
    void clearPacketEventsApi() {
        PacketEvents.setAPI(null);
    }

    @Test
    void aGlowingItemCarriesTheGlintOverrideFrom1205() {
        CirrusItem item = paper().glow();
        item.nbtData().setTag("modl", new NBTString("menu"));

        ItemStack converted = convert(item, ClientVersion.V_1_21);

        assertEquals(Optional.of(true), converted.getComponent(ComponentTypes.ENCHANTMENT_GLINT_OVERRIDE));
        NBTCompound customData = converted.getComponent(ComponentTypes.CUSTOM_DATA).orElseThrow(AssertionError::new);
        assertNull(customData.getTagOrNull("Enchantments"));
        assertNull(customData.getTagOrNull("ench"));
        assertNull(customData.getTagOrNull("HideFlags"));
    }

    @Test
    void aGlowingItemCarriesLegacyEnchantmentsAndHidesThemBefore113() {
        ItemStack converted = convert(paper().glow(), ClientVersion.V_1_8);

        NBTCompound nbt = converted.getNBT();
        assertNotNull(nbt);
        assertFalse(nbt.getCompoundListTagOrThrow("ench").getTags().isEmpty());
        assertNull(nbt.getTagOrNull("Enchantments"));
        assertEquals(1, nbt.getNumberTagValueOrThrow("HideFlags").intValue());
    }

    @Test
    void aGlowingItemCarriesEnchantmentsAndHidesThemFrom113() {
        ItemStack converted = convert(paper().glow(), ClientVersion.V_1_13);

        NBTCompound nbt = converted.getNBT();
        assertNotNull(nbt);
        assertFalse(nbt.getCompoundListTagOrThrow("Enchantments").getTags().isEmpty());
        assertNull(nbt.getTagOrNull("ench"));
        assertEquals(1, nbt.getNumberTagValueOrThrow("HideFlags").intValue());
    }

    @Test
    void anItemWithoutGlowHasNoGlint() {
        CirrusItem item = paper();

        assertFalse(convert(item, ClientVersion.V_1_21).getComponent(ComponentTypes.ENCHANTMENT_GLINT_OVERRIDE).isPresent());
        NBTCompound legacy = convert(item, ClientVersion.V_1_8).getNBT();
        assertTrue(legacy == null || (legacy.getTagOrNull("ench") == null && legacy.getTagOrNull("HideFlags") == null));
        NBTCompound flattened = convert(item, ClientVersion.V_1_13).getNBT();
        assertTrue(flattened == null || flattened.getTagOrNull("Enchantments") == null);
    }

    @Test
    void convertingAGlowingItemLeavesItsOwnDataUntouched() {
        CirrusItem item = paper().glow();

        convert(item, ClientVersion.V_1_8);
        convert(item, ClientVersion.V_1_13);

        assertTrue(item.nbtData().getTags().isEmpty());
    }

    @Test
    void aHexNameIsDownsampledToANamedColorForALegacyClient() {
        String name = legacyName(convert(named(), ClientVersion.V_1_8));

        assertTrue(name.contains("§c"), name);
        assertFalse(name.contains("§x"), name);
        assertFalse(name.contains("#"), name);
    }

    @Test
    void aHexNameIsDownsampledInJsonBefore116() {
        String name = legacyName(convert(named(), ClientVersion.V_1_15));

        assertTrue(name.contains("\"red\""), name);
        assertFalse(name.toLowerCase(Locale.ROOT).contains("#ff5454"), name);
    }

    @Test
    void aHexNameKeepsItsColorFrom116() {
        String name = legacyName(convert(named(), ClientVersion.V_1_16));

        assertTrue(name.toLowerCase(Locale.ROOT).contains("#ff5454"), name);
    }

    @Test
    void hexLoreIsSerializedForTheClientVersion() {
        CirrusItem item = paper().lore(CirrusChatElement.ofLegacyText(HEX_RED_NAME));

        NBTCompound display = convert(item, ClientVersion.V_1_8).getNBT().getCompoundTagOrThrow("display");
        String line = display.getStringListTagOrThrow("Lore").getTags().get(0).getValue();

        assertTrue(line.contains("§c"), line);
        assertFalse(line.contains("§x"), line);
    }

    @Test
    void loreBeyondTheLimitOfTheClientIsLeftOut() {
        CirrusChatElement[] lines = new CirrusChatElement[1_000];
        for (int i = 0; i < lines.length; i++) {
            lines[i] = CirrusChatElement.ofLegacyText("Line " + i);
        }
        CirrusItem item = paper().lore(lines);

        List<Component> components = convert(item, ClientVersion.V_1_21).getComponent(ComponentTypes.LORE).orElseThrow(AssertionError::new).getLines();
        List<NBTString> legacy = convert(item, ClientVersion.V_1_8).getNBT().getCompoundTagOrThrow("display").getStringListTagOrThrow("Lore").getTags();

        assertEquals(256, components.size());
        assertEquals(256, legacy.size());
        assertTrue(legacy.get(255).getValue().endsWith("Line 255"), legacy.get(255).getValue());
    }

    private static CirrusItem paper() {
        return new CirrusItem(CirrusItemType.of("minecraft:paper"));
    }

    private static CirrusItem named() {
        return paper().displayName(CirrusChatElement.ofLegacyText(HEX_RED_NAME));
    }

    private static ItemStack convert(CirrusItem item, ClientVersion version) {
        return PacketItemStackConverter.toPacketEventsItemStack(item, version.getProtocolVersion());
    }

    private static String legacyName(ItemStack item) {
        return item.getNBT().getCompoundTagOrThrow("display").getStringTagValueOrThrow("Name");
    }
}
