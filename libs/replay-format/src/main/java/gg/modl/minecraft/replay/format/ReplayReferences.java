package gg.modl.minecraft.replay.format;

import gg.modl.proto.modl.v1.ReplayBlockChange;
import gg.modl.proto.modl.v1.ReplayEffect;
import gg.modl.proto.modl.v1.ReplayEntityEffectRemove;
import gg.modl.proto.modl.v1.ReplayEntityEffectUpdate;
import gg.modl.proto.modl.v1.ReplayEntityEquipmentUpdate;
import gg.modl.proto.modl.v1.ReplayEntityMetadata;
import gg.modl.proto.modl.v1.ReplayEntityMetadataUpdate;
import gg.modl.proto.modl.v1.ReplayEntitySnapshot;
import gg.modl.proto.modl.v1.ReplayEntitySpawn;
import gg.modl.proto.modl.v1.ReplayEquipment;
import gg.modl.proto.modl.v1.ReplayEvent;
import gg.modl.proto.modl.v1.ReplayInventorySlot;
import gg.modl.proto.modl.v1.ReplayItemStack;
import gg.modl.proto.modl.v1.ReplayKeyframe;
import gg.modl.proto.modl.v1.ReplayTargetInventory;
import gg.modl.proto.modl.v1.ReplayTargetState;

final class ReplayReferences {
    private static final ReferenceShape ITEM = ReferenceShape.builder()
            .string(ReplayItemStack.ITEM_FIELD_NUMBER).build();
    private static final ReferenceShape EFFECT = ReferenceShape.builder()
            .string(ReplayEffect.EFFECT_FIELD_NUMBER).build();
    private static final ReferenceShape METADATA = ReferenceShape.builder()
            .message(ReplayEntityMetadata.ITEM_FIELD_NUMBER, ITEM)
            .optionalBlockState(ReplayEntityMetadata.BLOCK_STATE_FIELD_NUMBER).build();
    private static final ReferenceShape EQUIPMENT = ReferenceShape.builder()
            .message(ReplayEquipment.ITEM_FIELD_NUMBER, ITEM).build();
    private static final ReferenceShape INVENTORY_SLOT = ReferenceShape.builder()
            .message(ReplayInventorySlot.ITEM_FIELD_NUMBER, ITEM).build();
    private static final ReferenceShape ENTITY = ReferenceShape.builder()
            .string(ReplayEntitySnapshot.TYPE_FIELD_NUMBER)
            .message(ReplayEntitySnapshot.METADATA_FIELD_NUMBER, METADATA)
            .message(ReplayEntitySnapshot.EQUIPMENT_FIELD_NUMBER, EQUIPMENT)
            .message(ReplayEntitySnapshot.EFFECTS_FIELD_NUMBER, EFFECT).build();
    private static final ReferenceShape TARGET = ReferenceShape.builder()
            .message(ReplayTargetState.INVENTORY_FIELD_NUMBER, INVENTORY_SLOT).build();

    static final ReferenceShape KEYFRAME = ReferenceShape.builder()
            .message(ReplayKeyframe.ENTITIES_FIELD_NUMBER, ENTITY)
            .message(ReplayKeyframe.TARGET_FIELD_NUMBER, TARGET).build();
    static final ReferenceShape EVENT = ReferenceShape.builder()
            .message(ReplayEvent.ENTITY_SPAWN_FIELD_NUMBER, ReferenceShape.builder()
                    .message(ReplayEntitySpawn.ENTITY_FIELD_NUMBER, ENTITY).build())
            .message(ReplayEvent.ENTITY_METADATA_FIELD_NUMBER, ReferenceShape.builder()
                    .message(ReplayEntityMetadataUpdate.METADATA_FIELD_NUMBER, METADATA).build())
            .message(ReplayEvent.ENTITY_EQUIPMENT_FIELD_NUMBER, ReferenceShape.builder()
                    .message(ReplayEntityEquipmentUpdate.EQUIPMENT_FIELD_NUMBER, EQUIPMENT).build())
            .message(ReplayEvent.ENTITY_EFFECT_FIELD_NUMBER, ReferenceShape.builder()
                    .message(ReplayEntityEffectUpdate.EFFECT_FIELD_NUMBER, EFFECT).build())
            .message(ReplayEvent.ENTITY_EFFECT_REMOVE_FIELD_NUMBER, ReferenceShape.builder()
                    .string(ReplayEntityEffectRemove.EFFECT_FIELD_NUMBER).build())
            .message(ReplayEvent.BLOCK_CHANGE_FIELD_NUMBER, ReferenceShape.builder()
                    .blockState(ReplayBlockChange.STATE_FIELD_NUMBER).build())
            .message(ReplayEvent.TARGET_INVENTORY_FIELD_NUMBER, ReferenceShape.builder()
                    .message(ReplayTargetInventory.SLOTS_FIELD_NUMBER, INVENTORY_SLOT).build())
            .build();

    private ReplayReferences() {
    }
}
