package gg.modl.minecraft.replay.format;

import gg.modl.proto.modl.v1.ReplayBlockChange;
import gg.modl.proto.modl.v1.ReplayBlockEntity;
import gg.modl.proto.modl.v1.ReplayBlockPalette;
import gg.modl.proto.modl.v1.ReplayBlockState;
import gg.modl.proto.modl.v1.ReplayDimension;
import gg.modl.proto.modl.v1.ReplayDimensionChange;
import gg.modl.proto.modl.v1.ReplayEffect;
import gg.modl.proto.modl.v1.ReplayEnd;
import gg.modl.proto.modl.v1.ReplayEntityEffectRemove;
import gg.modl.proto.modl.v1.ReplayEntityEffectUpdate;
import gg.modl.proto.modl.v1.ReplayEntityEquipmentUpdate;
import gg.modl.proto.modl.v1.ReplayEntityMetadata;
import gg.modl.proto.modl.v1.ReplayEntityMetadataUpdate;
import gg.modl.proto.modl.v1.ReplayEntitySnapshot;
import gg.modl.proto.modl.v1.ReplayEntitySpawn;
import gg.modl.proto.modl.v1.ReplayEquipment;
import gg.modl.proto.modl.v1.ReplayEvent;
import gg.modl.proto.modl.v1.ReplayEventBatch;
import gg.modl.proto.modl.v1.ReplayHeader;
import gg.modl.proto.modl.v1.ReplayInventorySlot;
import gg.modl.proto.modl.v1.ReplayItemStack;
import gg.modl.proto.modl.v1.ReplayKeyframe;
import gg.modl.proto.modl.v1.ReplayStringTable;
import gg.modl.proto.modl.v1.ReplayTargetInventory;
import gg.modl.proto.modl.v1.ReplayTargetState;
import gg.modl.proto.modl.v1.ReplayWorldSection;

final class ReplayRules {
    private static final MessageRules ITEM = MessageRules.builder(ReplayItemStack.getDescriptor())
            .value(ReplayItemStack.ITEM_FIELD_NUMBER, ValueRule.STRING).build();
    private static final MessageRules EFFECT = MessageRules.builder(ReplayEffect.getDescriptor())
            .value(ReplayEffect.EFFECT_FIELD_NUMBER, ValueRule.STRING).build();
    private static final MessageRules METADATA = MessageRules.builder(ReplayEntityMetadata.getDescriptor())
            .message(ReplayEntityMetadata.ITEM_FIELD_NUMBER, ITEM)
            .value(ReplayEntityMetadata.BLOCK_STATE_FIELD_NUMBER, ValueRule.BLOCK_STATE).build();
    private static final MessageRules EQUIPMENT = MessageRules.builder(ReplayEquipment.getDescriptor())
            .message(ReplayEquipment.ITEM_FIELD_NUMBER, ITEM).build();
    private static final MessageRules INVENTORY_SLOT = MessageRules.builder(ReplayInventorySlot.getDescriptor())
            .message(ReplayInventorySlot.ITEM_FIELD_NUMBER, ITEM).build();
    private static final MessageRules ENTITY = MessageRules.builder(ReplayEntitySnapshot.getDescriptor())
            .value(ReplayEntitySnapshot.TYPE_FIELD_NUMBER, ValueRule.STRING)
            .message(ReplayEntitySnapshot.METADATA_FIELD_NUMBER, METADATA)
            .message(ReplayEntitySnapshot.EQUIPMENT_FIELD_NUMBER, EQUIPMENT)
            .message(ReplayEntitySnapshot.EFFECTS_FIELD_NUMBER, EFFECT)
            .counted(ReplayEntitySnapshot.EQUIPMENT_FIELD_NUMBER)
            .counted(ReplayEntitySnapshot.EFFECTS_FIELD_NUMBER).build();
    private static final MessageRules TARGET = MessageRules.builder(ReplayTargetState.getDescriptor())
            .message(ReplayTargetState.INVENTORY_FIELD_NUMBER, INVENTORY_SLOT)
            .counted(ReplayTargetState.INVENTORY_FIELD_NUMBER).build();
    private static final MessageRules DIMENSION = MessageRules.builder(ReplayDimension.getDescriptor())
            .value(ReplayDimension.HEIGHT_FIELD_NUMBER, ValueRule.DIMENSION_HEIGHT).build();

    static final MessageRules HEADER = MessageRules.builder(ReplayHeader.getDescriptor())
            .message(ReplayHeader.DIMENSION_FIELD_NUMBER, DIMENSION).build();
    static final MessageRules STRINGS = MessageRules.plain(ReplayStringTable.getDescriptor());
    static final MessageRules PALETTE = MessageRules.plain(ReplayBlockPalette.getDescriptor());
    static final MessageRules BLOCK_STATE = MessageRules.plain(ReplayBlockState.getDescriptor());
    static final MessageRules SECTION = MessageRules.builder(ReplayWorldSection.getDescriptor())
            .value(ReplayWorldSection.X_FIELD_NUMBER, ValueRule.SECTION_XZ)
            .value(ReplayWorldSection.Y_FIELD_NUMBER, ValueRule.SECTION_Y)
            .value(ReplayWorldSection.Z_FIELD_NUMBER, ValueRule.SECTION_XZ).build();
    static final MessageRules BLOCK_ENTITY = MessageRules.builder(ReplayBlockEntity.getDescriptor())
            .value(ReplayBlockEntity.X_FIELD_NUMBER, ValueRule.BLOCK_XZ)
            .value(ReplayBlockEntity.Y_FIELD_NUMBER, ValueRule.BLOCK_Y)
            .value(ReplayBlockEntity.Z_FIELD_NUMBER, ValueRule.BLOCK_XZ).build();
    static final MessageRules KEYFRAME = MessageRules.builder(ReplayKeyframe.getDescriptor())
            .message(ReplayKeyframe.ENTITIES_FIELD_NUMBER, ENTITY)
            .message(ReplayKeyframe.TARGET_FIELD_NUMBER, TARGET)
            .counted(ReplayKeyframe.PLAYERS_FIELD_NUMBER)
            .counted(ReplayKeyframe.ENTITIES_FIELD_NUMBER).build();
    static final MessageRules EVENT_BATCH = MessageRules.plain(ReplayEventBatch.getDescriptor());
    static final MessageRules EVENT = MessageRules.builder(ReplayEvent.getDescriptor())
            .message(ReplayEvent.ENTITY_SPAWN_FIELD_NUMBER, MessageRules.builder(ReplayEntitySpawn.getDescriptor())
                    .message(ReplayEntitySpawn.ENTITY_FIELD_NUMBER, ENTITY).build())
            .message(ReplayEvent.ENTITY_METADATA_FIELD_NUMBER, MessageRules.builder(ReplayEntityMetadataUpdate.getDescriptor())
                    .message(ReplayEntityMetadataUpdate.METADATA_FIELD_NUMBER, METADATA).build())
            .message(ReplayEvent.ENTITY_EQUIPMENT_FIELD_NUMBER, MessageRules.builder(ReplayEntityEquipmentUpdate.getDescriptor())
                    .message(ReplayEntityEquipmentUpdate.EQUIPMENT_FIELD_NUMBER, EQUIPMENT)
                    .counted(ReplayEntityEquipmentUpdate.EQUIPMENT_FIELD_NUMBER).build())
            .message(ReplayEvent.ENTITY_EFFECT_FIELD_NUMBER, MessageRules.builder(ReplayEntityEffectUpdate.getDescriptor())
                    .message(ReplayEntityEffectUpdate.EFFECT_FIELD_NUMBER, EFFECT).build())
            .message(ReplayEvent.ENTITY_EFFECT_REMOVE_FIELD_NUMBER, MessageRules.builder(ReplayEntityEffectRemove.getDescriptor())
                    .value(ReplayEntityEffectRemove.EFFECT_FIELD_NUMBER, ValueRule.STRING).build())
            .message(ReplayEvent.BLOCK_CHANGE_FIELD_NUMBER, MessageRules.builder(ReplayBlockChange.getDescriptor())
                    .value(ReplayBlockChange.X_FIELD_NUMBER, ValueRule.BLOCK_XZ)
                    .value(ReplayBlockChange.Y_FIELD_NUMBER, ValueRule.BLOCK_Y)
                    .value(ReplayBlockChange.Z_FIELD_NUMBER, ValueRule.BLOCK_XZ)
                    .value(ReplayBlockChange.STATE_FIELD_NUMBER, ValueRule.BLOCK_STATE).build())
            .message(ReplayEvent.TARGET_INVENTORY_FIELD_NUMBER, MessageRules.builder(ReplayTargetInventory.getDescriptor())
                    .message(ReplayTargetInventory.SLOTS_FIELD_NUMBER, INVENTORY_SLOT)
                    .counted(ReplayTargetInventory.SLOTS_FIELD_NUMBER).build())
            .message(ReplayEvent.DIMENSION_CHANGE_FIELD_NUMBER, MessageRules.builder(ReplayDimensionChange.getDescriptor())
                    .message(ReplayDimensionChange.DIMENSION_FIELD_NUMBER, DIMENSION).build())
            .message(ReplayEvent.BLOCK_ENTITY_FIELD_NUMBER, BLOCK_ENTITY)
            .build();
    static final MessageRules END = MessageRules.plain(ReplayEnd.getDescriptor());

    private ReplayRules() {
    }
}
