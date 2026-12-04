package dev.simplix.cirrus.common.packet;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.sound.SoundCategory;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntitySoundEffect;
import dev.simplix.cirrus.model.CirrusSound;
import dev.simplix.cirrus.model.CirrusSoundCategory;
import dev.simplix.cirrus.model.SimpleSound;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class PacketSoundsTest {

    private static final int ENTITY_ID = 4711;
    private static final SimpleSound CHIME =
        new SimpleSound(CirrusSound.BLOCK_NOTE_BLOCK_CHIME, CirrusSoundCategory.AMBIENT, .4f, 1.5f);

    @BeforeEach
    void setUpPacketEventsApi() {
        PacketEvents.setAPI(new TestPacketEventsApi());
    }

    @AfterEach
    void clearPacketEventsApi() {
        PacketEvents.setAPI(null);
    }

    @Test
    void aModernClientHearsTheSoundAtItsOwnEntity() {
        WrapperPlayServerEntitySoundEffect packet = PacketSounds.packetFor(user(ClientVersion.V_1_21), CHIME)
            .orElseThrow(AssertionError::new);

        assertEquals(ENTITY_ID, packet.getEntityId());
        assertEquals(SoundCategory.AMBIENT, packet.getSoundCategory());
        assertEquals(.4f, packet.getVolume());
        assertEquals(1.5f, packet.getPitch());
    }

    @Test
    void aClientWithoutEntitySoundsGetsNoPacket() {
        assertFalse(PacketSounds.packetFor(user(ClientVersion.V_1_8), CHIME).isPresent());
    }

    @Test
    void anUnknownSoundSendsNothing() {
        SimpleSound unknown = SimpleSound.of(CirrusSound.of("modl:no.such.sound"));

        assertFalse(PacketSounds.packetFor(user(ClientVersion.V_1_21), unknown).isPresent());
        assertFalse(PacketSounds.packetFor(user(ClientVersion.V_1_21), unknown).isPresent());
    }

    @Test
    void noUserPlaysNothing() {
        PacketSounds.playAtPlayer(null, CHIME);
    }

    private static User user(ClientVersion version) {
        User user = TestUsers.withUuid(UUID.fromString("33333333-3333-3333-3333-333333333333"));
        user.setClientVersion(version);
        user.setEntityId(ENTITY_ID);
        return user;
    }
}
