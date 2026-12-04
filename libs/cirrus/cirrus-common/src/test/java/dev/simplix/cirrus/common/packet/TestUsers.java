package dev.simplix.cirrus.common.packet;

import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import java.lang.reflect.Field;
import java.util.UUID;
import sun.misc.Unsafe;

final class TestUsers {

    private TestUsers() {
    }

    static User withUuid(UUID uuid) {
        try {
            Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            Unsafe unsafe = (Unsafe) unsafeField.get(null);
            User user = (User) unsafe.allocateInstance(User.class);

            Field profileField = User.class.getDeclaredField("profile");
            profileField.setAccessible(true);
            profileField.set(user, new UserProfile(uuid, "player"));
            return user;
        } catch (ReflectiveOperationException e) {
            throw new LinkageError("The PacketEvents User test double could not be built", e);
        }
    }
}
