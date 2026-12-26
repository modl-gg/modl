package gg.modl.minecraft.replay.recording;

import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityType;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MetadataTranslatorTest {
    private static final byte SHEARED_RED_WOOL = 0x10 | 14;
    private static final int RED = 14;

    @ParameterizedTest
    @CsvSource({
            "V_1_9_4, 11, 12, 14",
            "V_1_10_2, 12, 13, 15",
            "V_1_13_2, 12, 13, 15",
            "V_1_14_4, 14, 15, 17",
            "V_1_15_2, 15, 16, 18",
            "V_1_16_5, 15, 16, 18",
            "V_1_17_1, 16, 17, 19",
            "V_1_19_3, 16, 17, 19",
            "V_1_19_4, 16, 17, 18",
            "V_1_21_11, 16, 17, 18",
            "V_26_1, 16, 18, 19",
            "V_26_4, 16, 18, 19"
    })
    void babiesWoolAndHorsesAreReadAtTheIndexOfTheServerVersion(ServerVersion version, int baby, int wool, int horse) {
        MetadataTranslator translator = translator(version);

        assertEquals(MetadataValues.EMPTY.withBaby(true), translate(translator, flag(baby, true), EntityTypes.COW));
        assertEquals(MetadataValues.EMPTY.withBaby(false), translate(translator, flag(baby, false), EntityTypes.ZOMBIE));
        assertEquals(MetadataValues.EMPTY.withVariant(RED),
                translate(translator, new EntityData<>(wool, EntityDataTypes.BYTE, SHEARED_RED_WOOL), EntityTypes.SHEEP));
        assertEquals(MetadataValues.EMPTY.withVariant(3), translate(translator, new EntityData<>(horse, EntityDataTypes.INT, 3), EntityTypes.HORSE));
    }

    @Test
    void aLegacyAgeBelowZeroIsABabyAndALegacyZombieFlagIsOne() {
        MetadataTranslator translator = translator(ServerVersion.V_1_8_8);

        assertEquals(MetadataValues.EMPTY.withBaby(true), translate(translator, value(12, -1), EntityTypes.COW));
        assertEquals(MetadataValues.EMPTY.withBaby(false), translate(translator, value(12, 1), EntityTypes.COW));
        assertEquals(MetadataValues.EMPTY.withBaby(true), translate(translator, value(12, 1), EntityTypes.ZOMBIE));
        assertEquals(MetadataValues.EMPTY.withVariant(RED), translate(translator, value(16, SHEARED_RED_WOOL), EntityTypes.SHEEP));
        assertEquals(MetadataValues.EMPTY.withVariant(2), translate(translator, new EntityData<>(20, EntityDataTypes.INT, 2), EntityTypes.HORSE));
    }

    @Test
    void theSameIndexOfAnotherEntityMeansNothing() {
        MetadataTranslator translator = translator(ServerVersion.V_1_21_4);

        assertEquals(MetadataValues.EMPTY, translate(translator, flag(16, true), EntityTypes.CREEPER));
        assertEquals(MetadataValues.EMPTY, translate(translator, value(17, RED), EntityTypes.COW));
        assertEquals(MetadataValues.EMPTY, translate(translator, new EntityData<>(18, EntityDataTypes.INT, 3), EntityTypes.CAT));
        assertEquals(MetadataValues.EMPTY, translate(translator, flag(16, true), null));
    }

    @Test
    void healthIsReadForLivingEntitiesAndAbsorptionForPlayersOnly() {
        MetadataTranslator translator = translator(ServerVersion.V_1_21_4);

        assertEquals(MetadataValues.EMPTY.withHealth(7F), translate(translator, number(9, 7F), EntityTypes.COW));
        assertEquals(MetadataValues.EMPTY.withAbsorption(4F), translate(translator, number(15, 4F), EntityTypes.PLAYER));
        assertEquals(MetadataValues.EMPTY, translate(translator, number(15, 4F), EntityTypes.COW));
        assertEquals(MetadataValues.EMPTY, translate(translator, number(9, 7F), EntityTypes.ITEM));
    }

    @Test
    void babyAndVariantSurviveTheJournalAndAMerge() {
        MetadataValues values = MetadataValues.EMPTY.withBaby(false).withVariant(RED);
        RecordWriter out = RecordEncoder.entityMetadata(0, 7, values);
        MetadataValues[] read = new MetadataValues[1];
        Records.decode(new RecordReader(out.bytes(), 0, out.length()), new ForwardingVisitor(
                new WorldModel(0, TappedRecording.TARGET, 0, TappedRecording.TARGET_ENTITY)) {
            @Override
            public void entityMetadata(long time, int entityId, MetadataValues decoded) {
                read[0] = decoded;
            }
        });

        assertEquals(values, read[0]);
        assertEquals(MetadataValues.EMPTY.withBaby(true).withVariant(RED), values.mergedWith(MetadataValues.EMPTY.withBaby(true)));
    }

    private static MetadataTranslator translator(ServerVersion version) {
        TestPacketEvents.install(version);
        return new TranslationContext(version, new NameTable()).getMetadata();
    }

    private static MetadataValues translate(MetadataTranslator translator, EntityData<?> data, @Nullable EntityType type) {
        return translator.translate(Collections.<EntityData<?>>singletonList(data), type);
    }

    private static EntityData<?> flag(int index, boolean value) {
        return new EntityData<>(index, EntityDataTypes.BOOLEAN, value);
    }

    private static EntityData<?> value(int index, int value) {
        return new EntityData<>(index, EntityDataTypes.BYTE, (byte) value);
    }

    private static EntityData<?> number(int index, float value) {
        return new EntityData<>(index, EntityDataTypes.FLOAT, value);
    }
}
