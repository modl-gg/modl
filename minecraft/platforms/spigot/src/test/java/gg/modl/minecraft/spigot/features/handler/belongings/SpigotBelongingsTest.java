package gg.modl.minecraft.spigot.features.handler.belongings;

import gg.modl.minecraft.features.staffmode.custody.BelongingsException;
import gg.modl.minecraft.features.staffmode.custody.Vitals;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpigotBelongingsTest {
    private static final UUID PLAYER = UUID.randomUUID();
    private static final UUID CUSTODY = UUID.randomUUID();
    private static final Vitals VITALS = new Vitals(1395, 30, 0.42f, 17.5, 14, 3.25f, 1.5f);

    private final Player player = mock(Player.class);
    private final PlayerInventory inventory = mock(PlayerInventory.class);
    private final CustodyMark mark = mock(CustodyMark.class);
    private final SpigotBelongings belongings = new SpigotBelongings(Optional.of(mark));
    private ItemStack[] contents = new ItemStack[36];
    private ItemStack[] armor = new ItemStack[4];
    private GameMode mode = GameMode.SURVIVAL;
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void playerIsOnline() {
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(() -> Bukkit.getPlayer(PLAYER)).thenReturn(player);
        when(player.getInventory()).thenReturn(inventory);
        when(player.getMaxHealth()).thenReturn(20.0);
        when(player.getGameMode()).thenAnswer(call -> mode);
        doAnswer(call -> mode = call.getArgument(0)).when(player).setGameMode(any(GameMode.class));
        when(inventory.getContents()).thenAnswer(call -> contents);
        when(inventory.getArmorContents()).thenAnswer(call -> armor);
        doAnswer(call -> contents = call.getArgument(0)).when(inventory).setContents(any(ItemStack[].class));
        doAnswer(call -> armor = call.getArgument(0)).when(inventory).setArmorContents(any(ItemStack[].class));
        doAnswer(call -> contents = new ItemStack[contents.length]).when(inventory).clear();
        when(mark.read(player)).thenReturn(Optional.of(CUSTODY));
    }

    @AfterEach
    void releaseBukkit() {
        bukkit.close();
    }

    @Test
    void theMarkIsWrittenAndReadBackBeforeAnythingIsCleared() throws BelongingsException {
        belongings.takeAway(PLAYER, CUSTODY);

        InOrder order = inOrder(mark, inventory);
        order.verify(mark).write(player, CUSTODY);
        order.verify(mark).read(player);
        order.verify(inventory).clear();
        order.verify(inventory).setArmorContents(any(ItemStack[].class));
        verify(mark, never()).clear(player);
    }

    @Test
    void aMarkThatDoesNotStickClearsNothing() {
        when(mark.read(player)).thenReturn(Optional.empty());

        assertThrows(BelongingsException.class, () -> belongings.takeAway(PLAYER, CUSTODY));

        verify(inventory, never()).clear();
        verify(inventory, never()).setArmorContents(any(ItemStack[].class));
        verify(mark).clear(player);
    }

    @Test
    void aServerWithoutAMarkTakesNothing() {
        assertThrows(BelongingsException.class, () -> new SpigotBelongings(Optional.empty()).takeAway(PLAYER, CUSTODY));

        verify(inventory, never()).clear();
        verify(inventory, never()).setArmorContents(any(ItemStack[].class));
    }

    @Test
    void whatWasTakenComesBackWithTheGameModeAndTheVitals() throws BelongingsException {
        contents[3] = new ItemStack(Material.DIAMOND, 5);
        armor[3] = new ItemStack(Material.IRON_HELMET);
        CapturedBelongings captured = captured(contents.clone(), armor.clone(), GameMode.ADVENTURE);

        belongings.takeAway(PLAYER, CUSTODY);
        assertNull(contents[3]);
        assertNull(armor[3]);
        mode = GameMode.CREATIVE;
        belongings.giveBack(PLAYER, captured);

        assertEquals(Material.DIAMOND, contents[3].getType());
        assertEquals(5, contents[3].getAmount());
        assertEquals(Material.IRON_HELMET, armor[3].getType());
        assertEquals(GameMode.ADVENTURE, mode);
        verify(player).setLevel(30);
        verify(player).setHealth(17.5);
    }

    @Test
    void theMarkIsClearedAfterEverythingIsBack() throws BelongingsException {
        belongings.giveBack(PLAYER, captured(new ItemStack[36], new ItemStack[4], GameMode.SURVIVAL));

        InOrder order = inOrder(player, inventory, mark);
        order.verify(inventory).setContents(any(ItemStack[].class));
        order.verify(inventory).setArmorContents(any(ItemStack[].class));
        order.verify(player).setExhaustion(1.5f);
        order.verify(mark).clear(player);
    }

    @Test
    void aRefusedGameModeRestoresNothingAndKeepsTheMark() {
        mode = GameMode.CREATIVE;
        doAnswer(call -> null).when(player).setGameMode(any(GameMode.class));

        assertThrows(BelongingsException.class,
                () -> belongings.giveBack(PLAYER, captured(new ItemStack[36], new ItemStack[4], GameMode.SURVIVAL)));

        verifyNothingRestored();
    }

    @Test
    void anInventoryWithTooFewSlotsRestoresNothingAndKeepsTheMark() {
        ItemStack[] saved = new ItemStack[41];
        saved[40] = new ItemStack(Material.SHEARS);

        assertThrows(BelongingsException.class,
                () -> belongings.giveBack(PLAYER, captured(saved, new ItemStack[4], GameMode.ADVENTURE)));

        assertEquals(GameMode.SURVIVAL, mode);
        verifyNothingRestored();
    }

    private void verifyNothingRestored() {
        verify(inventory, never()).setContents(any(ItemStack[].class));
        verify(inventory, never()).setArmorContents(any(ItemStack[].class));
        verify(player, never()).setLevel(anyInt());
        verify(mark, never()).clear(player);
    }

    private static CapturedBelongings captured(ItemStack[] contents, ItemStack[] armor, GameMode mode) {
        return new CapturedBelongings(contents, armor, mode, VITALS, "");
    }
}
