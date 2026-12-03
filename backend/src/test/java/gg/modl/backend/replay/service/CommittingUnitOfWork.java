package gg.modl.backend.replay.service;

import gg.modl.backend.database.UnitOfWork;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

final class CommittingUnitOfWork implements UnitOfWork {
    private final List<Runnable> pending = new ArrayList<>();
    private boolean insideWrite;

    boolean insideWrite() {
        return insideWrite;
    }

    @Override
    public <T> T write(Supplier<T> unit) {
        if (insideWrite) {
            return unit.get();
        }
        insideWrite = true;
        T result;
        try {
            result = unit.get();
        } catch (RuntimeException failure) {
            pending.clear();
            throw failure;
        } finally {
            insideWrite = false;
        }
        List<Runnable> effects = List.copyOf(pending);
        pending.clear();
        effects.forEach(Runnable::run);
        return result;
    }

    @Override
    public void write(Runnable unit) {
        write(() -> {
            unit.run();
            return null;
        });
    }

    @Override
    public <T> T read(Supplier<T> unit) {
        return unit.get();
    }

    @Override
    public <T> T report(Supplier<T> unit) {
        return unit.get();
    }

    @Override
    public void afterCommit(Runnable effect) {
        if (!insideWrite) {
            throw new IllegalStateException("afterCommit needs a running write unit");
        }
        pending.add(effect);
    }
}
