package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.features.freeze.FreezeCore;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.features.staffmode.StaffModeCore;
import gg.modl.minecraft.modded.adapter.GameBootstrap;
import gg.modl.minecraft.modded.adapter.compat.ClickEvents;
import gg.modl.minecraft.modded.adapter.compat.TestPlayers;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InteractionsTest {
    private static final BlockPos POSITION = new BlockPos(10, 64, 10);
    private static final int CHEST_SLOTS = 27;

    private final UUID staff = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();
    private final StaffModeCore staffMode = mock(StaffModeCore.class);
    private final Level level = mock(Level.class);
    private final Interactions interactions = new Interactions(
            new PlayerGuards(mock(FreezeCore.class), staffMode, mock(Visibility.class)), mock(FeaturesLocaleManager.class));

    @BeforeAll
    static void bootstrap() {
        GameBootstrap.run();
    }

    @Test
    void oneMainHandClickOnAPlayerSelectsThemOnce() {
        click(InteractionHand.MAIN_HAND);

        verify(staffMode, times(1)).handleTargetSelect(staff, 0, target);
    }

    @Test
    void theOffHandNeverSelects() {
        click(InteractionHand.OFF_HAND);

        verify(staffMode, never()).handleTargetSelect(any(), anyInt(), any());
    }

    @Test
    void bothHalvesOfADoubleChestShowTheWholeChest() {
        BlockState left = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.LEFT);
        BlockPos neighbour = POSITION.relative(ChestBlock.getConnectedDirection(left));
        ChestBlockEntity leftHalf = chest(POSITION, left);
        ChestBlockEntity rightHalf = chest(neighbour, left.setValue(ChestBlock.TYPE, ChestType.RIGHT));

        for (BlockPos clicked : new BlockPos[]{POSITION, neighbour}) {
            CompoundContainer whole = assertInstanceOf(CompoundContainer.class, Interactions.containerAt(level, clicked));
            assertEquals(2 * CHEST_SLOTS, whole.getContainerSize());
            assertTrue(whole.contains(leftHalf));
            assertTrue(whole.contains(rightHalf));
        }
    }

    @Test
    void aSingleChestShowsItsOwnSlots() {
        ChestBlockEntity single = chest(POSITION, Blocks.CHEST.defaultBlockState());

        Container shown = Interactions.containerAt(level, POSITION);

        assertSame(single, shown);
        assertEquals(CHEST_SLOTS, single.getContainerSize());
    }

    @Test
    void aBarrelIsShownAndStoneIsNot() {
        BlockState barrel = Blocks.BARREL.defaultBlockState();
        BarrelBlockEntity contents = place(POSITION, barrel, new BarrelBlockEntity(POSITION, barrel));
        when(level.getBlockState(POSITION.above())).thenReturn(Blocks.STONE.defaultBlockState());

        assertSame(contents, Interactions.containerAt(level, POSITION));
        assertNull(Interactions.containerAt(level, POSITION.above()));
    }

    private void click(InteractionHand hand) {
        when(staffMode.isInStaffMode(staff)).thenReturn(true);
        ServerPlayer player = TestPlayers.withId(staff);
        Inventory inventory = mock(Inventory.class);
        when(player.getInventory()).thenReturn(inventory);
        ServerPlayer clicked = TestPlayers.withId(target);

        for (boolean atPosition : ClickEvents.positionsOfOneClick()) {
            assertFalse(interactions.allowsUseEntity(player, hand, clicked, atPosition));
        }
    }

    private ChestBlockEntity chest(BlockPos pos, BlockState state) {
        return place(pos, state, new ChestBlockEntity(pos, state));
    }

    private <T extends BlockEntity> T place(BlockPos pos, BlockState state, T entity) {
        when(level.getBlockState(pos)).thenReturn(state);
        when(level.getBlockEntity(pos)).thenReturn(entity);
        return entity;
    }
}
