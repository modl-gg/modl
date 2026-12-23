package gg.modl.backend.player.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.InOrder;

class MuteChannelPushesTest {
    private static final String MUTE_ID = "MUTE0001";
    private static final Duration WAIT = Duration.ofSeconds(10);

    private final PerThreadUnitOfWork unitOfWork = new PerThreadUnitOfWork();
    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private final PunishmentRealtimePublisher realtime = mock(PunishmentRealtimePublisher.class);
    private final Server server = mock(Server.class);
    private final AtomicReference<PunishmentRecord> stored = new AtomicReference<>(record());
    private final MuteChannelPushes pushes = new MuteChannelPushes(unitOfWork, punishments, realtime);

    @Test
    void eachPushCarriesTheStateCommittedWhenItIsReadNotWhenItsUnitRan() {
        when(punishments.findById(MUTE_ID)).thenAnswer(call -> Optional.of(stored.get()));
        PunishmentRecord voiceOff = record();
        PunishmentRecord voiceOn = record();

        unitOfWork.write(() -> {
            pushes.publishAfterCommit(server, MUTE_ID);
            stored.set(voiceOff);
        });
        unitOfWork.write(() -> {
            stored.set(voiceOn);
            pushes.publishAfterCommit(server, MUTE_ID);
        });

        InOrder order = inOrder(realtime);
        order.verify(realtime).muteChannelsChanged(eq(server), same(voiceOff));
        order.verify(realtime).muteChannelsChanged(eq(server), same(voiceOn));
    }

    @Test
    @Timeout(30)
    void aLaterCommitWaitsForAnEarlierReadSoTheNewerStateIsSentLast() throws InterruptedException {
        PunishmentRecord older = stored.get();
        PunishmentRecord newer = record();
        CountDownLatch olderRead = new CountDownLatch(1);
        CountDownLatch releaseOlder = new CountDownLatch(1);
        when(punishments.findById(MUTE_ID)).thenAnswer(call -> {
            PunishmentRecord read = stored.get();
            if (read == older) {
                olderRead.countDown();
                assertThat(releaseOlder.await(WAIT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
            }
            return Optional.of(read);
        });

        Thread first = new Thread(() -> unitOfWork.write(() -> pushes.publishAfterCommit(server, MUTE_ID)));
        first.start();
        assertThat(olderRead.await(WAIT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
        Thread second = new Thread(() -> unitOfWork.write(() -> {
            stored.set(newer);
            pushes.publishAfterCommit(server, MUTE_ID);
        }));
        second.start();
        awaitBlocked(second);
        verifyNoInteractions(realtime);

        releaseOlder.countDown();
        first.join(WAIT.toMillis());
        second.join(WAIT.toMillis());

        InOrder order = inOrder(realtime);
        order.verify(realtime).muteChannelsChanged(eq(server), same(older));
        order.verify(realtime).muteChannelsChanged(eq(server), same(newer));
    }

    private static void awaitBlocked(Thread thread) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (thread.getState() != Thread.State.WAITING) {
            assertThat(thread.isAlive()).isTrue();
            assertThat(System.nanoTime()).isLessThan(deadline);
            Thread.sleep(5);
        }
    }

    private static PunishmentRecord record() {
        Punishment punishment = new Punishment();
        punishment.setId(MUTE_ID);
        return new PunishmentRecord("player0000000001", "11111111-2222-3333-4444-555555555555", "Player", punishment, 0);
    }

    private static final class PerThreadUnitOfWork implements UnitOfWork {
        private final ThreadLocal<DirectUnitOfWork> units = ThreadLocal.withInitial(DirectUnitOfWork::new);

        @Override
        public <T> T write(Supplier<T> unit) {
            return units.get().write(unit);
        }

        @Override
        public void write(Runnable unit) {
            units.get().write(unit);
        }

        @Override
        public <T> T read(Supplier<T> unit) {
            return units.get().read(unit);
        }

        @Override
        public <T> T report(Supplier<T> unit) {
            return units.get().report(unit);
        }

        @Override
        public void afterCommit(Runnable effect) {
            units.get().afterCommit(effect);
        }
    }
}
