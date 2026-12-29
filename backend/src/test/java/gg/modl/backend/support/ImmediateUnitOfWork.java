package gg.modl.backend.support;

import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.database.failure.ConstraintViolations;
import gg.modl.backend.database.failure.DiskFullNotice;
import gg.modl.backend.database.unit.ReadLanes;
import gg.modl.backend.database.unit.ReportExecutor;
import gg.modl.backend.database.unit.TransactionalUnitOfWork;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.database.unit.WritePause;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

public final class ImmediateUnitOfWork implements UnitOfWork {
    private final AtomicInteger writes = new AtomicInteger();
    private final ThreadLocal<Boolean> insideWrite = ThreadLocal.withInitial(() -> false);
    private final UnitOfWork units = new TransactionalUnitOfWork(
        new NoDatabaseTransactions(),
        new ConstraintViolations(DatabaseDialect.SQLITE, new DiskFullNotice(new OperatorNotice(), Clock.systemUTC())),
        ReadLanes.of(DatabaseDialect.SQLITE),
        new InPlaceReports(),
        attempt -> writes.incrementAndGet(),
        new WritePause());

    public int writes() {
        return writes.get();
    }

    public boolean insideWrite() {
        return insideWrite.get();
    }

    @Override
    public <T> T write(Supplier<T> unit) {
        if (insideWrite()) {
            return units.write(unit);
        }
        return units.write(() -> {
            insideWrite.set(true);
            try {
                return unit.get();
            } finally {
                insideWrite.remove();
            }
        });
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
        return units.read(unit);
    }

    @Override
    public <T> T report(Supplier<T> unit) {
        return units.report(unit);
    }

    @Override
    public <T> T search(Supplier<T> unit) {
        return units.search(unit);
    }

    @Override
    public void afterCommit(Runnable effect) {
        units.afterCommit(effect);
    }

    private static final class InPlaceReports implements ReportExecutor {
        @Override
        public <T> T run(Supplier<T> report) {
            return report.get();
        }
    }

    private static final class NoDatabaseTransactions extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    }
}
