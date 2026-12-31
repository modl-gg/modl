package gg.modl.minecraft.core.login;

import gg.modl.minecraft.api.http.request.PlayerLoginRequest;
import gg.modl.minecraft.api.http.response.ActivePunishments;
import gg.modl.minecraft.api.http.response.WaitingAppealCode;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class AdmissionsTest {
    private final AtomicLong nanos = new AtomicLong();
    private final Admissions admissions = new Admissions(nanos::get);

    @Test
    void anAdmissionIsTakenOnce() {
        UUID player = UUID.randomUUID();
        Admission admission = admission(player);
        admissions.admit(player, admission);

        assertSame(admission, admissions.take(player));
        assertNull(admissions.take(player));
    }

    @Test
    void anAdmissionOlderThanItsLifetimeIsNotTaken() {
        UUID player = UUID.randomUUID();
        admissions.admit(player, admission(player));

        nanos.addAndGet(Admissions.LIFETIME_NANOS + 1);

        assertNull(admissions.take(player));
    }

    @Test
    void aForgottenAdmissionIsGone() {
        UUID player = UUID.randomUUID();
        admissions.admit(player, admission(player));

        admissions.forget(player);

        assertNull(admissions.take(player));
    }

    @Test
    void theOldestAdmissionIsDroppedAboveTheCapacity() {
        UUID oldest = UUID.randomUUID();
        admissions.admit(oldest, admission(oldest));
        UUID newest = oldest;
        for (int index = 0; index < Admissions.CAPACITY; index++) {
            newest = UUID.randomUUID();
            admissions.admit(newest, admission(newest));
        }

        assertNull(admissions.take(oldest));
        assertNotNull(admissions.take(newest));
    }

    @Test
    void expiredAdmissionsAreDroppedWhenANewOneArrives() {
        UUID expired = UUID.randomUUID();
        admissions.admit(expired, admission(expired));
        nanos.addAndGet(Admissions.LIFETIME_NANOS + 1);
        UUID fresh = UUID.randomUUID();
        admissions.admit(fresh, admission(fresh));

        nanos.set(0);

        assertNull(admissions.take(expired));
        assertNotNull(admissions.take(fresh));
    }

    private static Admission admission(UUID player) {
        return new Admission(new PlayerLoginRequest(player.toString(), "modltester", "203.0.113.7", null, "hub"),
                ActivePunishments.none(), 0L, Collections.<WaitingAppealCode>emptyList());
    }
}
