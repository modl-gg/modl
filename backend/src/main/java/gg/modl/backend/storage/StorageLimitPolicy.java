package gg.modl.backend.storage;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.ratelimit.BucketSpec;
import gg.modl.backend.infrastructure.ratelimit.NetworkBudget;
import gg.modl.backend.infrastructure.util.ByteFormatUtil;
import gg.modl.backend.infrastructure.web.ClientNetwork;
import gg.modl.backend.storage.repository.PrefixUsage;
import gg.modl.backend.storage.repository.StorageFileRepository;
import gg.modl.backend.storage.repository.StorageReservation;
import gg.modl.backend.storage.repository.StorageReservationRepository;
import io.github.bucket4j.Bucket;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;

@Component
public class StorageLimitPolicy {
    public static final Duration CONFIRMATION_GRACE = Duration.ofMinutes(15);
    static final int MAX_PUBLIC_FILES_PER_RECORD = 25;
    static final long MAX_PUBLIC_BYTES_PER_RECORD = 512L * 1024 * 1024;
    static final int MAX_UNCONFIRMED_FILES_PER_STAFF = 25;
    static final int MAX_UNCONFIRMED_LARGEST_FILES_PER_STAFF = 5;
    static final int PUBLIC_CLIENT_MEGABYTES = 64;
    static final BucketSpec PUBLIC_CLIENT_BUDGET = publicMegabytes("PUBLIC_UPLOAD_MEGABYTES", PUBLIC_CLIENT_MEGABYTES);
    static final BucketSpec PUBLIC_IPV6_SITE_BUDGET = publicMegabytes("PUBLIC_UPLOAD_SITE_MEGABYTES", 192);
    static final BucketSpec PUBLIC_IPV6_PROVIDER_BUDGET = publicMegabytes("PUBLIC_UPLOAD_PROVIDER_MEGABYTES", 384);
    private static final NetworkBudget PUBLIC_UPLOADS =
        new NetworkBudget(PUBLIC_CLIENT_BUDGET, PUBLIC_IPV6_SITE_BUDGET, PUBLIC_IPV6_PROVIDER_BUDGET);
    private static final long BYTES_PER_MEGABYTE = 1024L * 1024;

    private static final String LOW_DISK_SPACE_MESSAGE = "The server is running low on disk space";

    private final UploadLimits uploadLimits;
    private final ConfirmedStorageTotal confirmedStorageTotal;
    private final StorageFileRepository storageFileRepository;
    private final StorageReservationRepository reservationRepository;
    private final ObjectStorage objectStorage;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final DataSize temporaryUploadCap;
    private final Duration temporaryUploadWindow;
    private final BucketPool bucketPool;
    private final UnconfirmedStaffUploads unconfirmedStaffUploads;
    private final ReentrantLock admissionLock = new ReentrantLock();

    public StorageLimitPolicy(
        UploadLimits uploadLimits,
        ConfirmedStorageTotal confirmedStorageTotal,
        StorageFileRepository storageFileRepository,
        StorageReservationRepository reservationRepository,
        ObjectStorage objectStorage,
        UnitOfWork unitOfWork,
        Clock clock,
        BucketPool bucketPool,
        @Value("${modl.storage.temp-upload.max-bytes:512MB}") DataSize temporaryUploadCap,
        @Value("${modl.storage.temp-upload.window:PT6H}") Duration temporaryUploadWindow
    ) {
        this.uploadLimits = uploadLimits;
        this.confirmedStorageTotal = confirmedStorageTotal;
        this.storageFileRepository = storageFileRepository;
        this.reservationRepository = reservationRepository;
        this.objectStorage = objectStorage;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
        this.bucketPool = bucketPool;
        this.unconfirmedStaffUploads = new UnconfirmedStaffUploads(reservationRepository);
        this.temporaryUploadCap = temporaryUploadCap;
        this.temporaryUploadWindow = temporaryUploadWindow;
    }

    public long maxUploadBytes(MediaCategory category) {
        return category.limitBytes(uploadLimits.maxUploadBytes());
    }

    public long maxPublicUploadBytes(MediaCategory category) {
        return Math.min(maxUploadBytes(category), PUBLIC_CLIENT_MEGABYTES * BYTES_PER_MEGABYTE);
    }

    public boolean acceptsVisitorFiles() {
        long largestFile = maxPublicUploadBytes(MediaCategory.TICKET);
        ReservedBytes reserved = reservationRepository.sumReserved();
        return fitsVisitorSpace(largestFile)
            && totalShortage(reserved.total() + largestFile) <= 0
            && diskHolds(reserved.inFlight() + largestFile);
    }

    private boolean diskHolds(long bytes) {
        try {
            return objectStorage.hasCapacityFor(bytes);
        } catch (UncheckedIOException unreadableFolder) {
            return false;
        }
    }

    public Instant uploadDeadline() {
        return clock.instant().plus(UploadTarget.VALIDITY);
    }

    public void cancel(String key) {
        reservationRepository.release(List.of(key));
    }

    public void reserve(String key, long bytes, Instant uploadDeadline) {
        admit(key, bytes, uploadDeadline, new AuthenticatedUpload(0));
    }

    public void reserveForStaff(String key, long bytes, Instant uploadDeadline, String account) {
        admit(key, bytes, uploadDeadline, new Admission() {
            @Override
            public UploadOrigin origin() {
                return UploadOrigin.AUTHENTICATED;
            }

            @Override
            public long growth(long requested) {
                return requested;
            }

            @Override
            public void require(long requested) {
                requireStaffBudget(account, requested);
            }

            @Override
            public void charge(long requested) {
                unconfirmedStaffUploads.add(account, key);
            }
        });
    }

    public void reserveRewrite(String key, long bytes, long replacedBytes, Instant uploadDeadline) {
        admit(key, bytes, uploadDeadline, new AuthenticatedUpload(replacedBytes));
    }

    public boolean reserveReplacement(String uploadKey, String replacementKey, long bytes) {
        return unitOfWork.write(() -> reservationRepository.find(uploadKey)
            .filter(upload -> bytes >= 0 && bytes <= upload.bytes())
            .map(upload -> {
                reservationRepository.reserve(upload.replacedBy(replacementKey, bytes));
                return true;
            })
            .orElse(false));
    }

    public void reservePublic(String key, long bytes, Instant uploadDeadline, PublicUpload upload) {
        List<Bucket> clientBudgets = PUBLIC_UPLOADS.buckets(bucketPool, "", ClientNetwork.identifiedBy(upload.clientNetwork()));
        admit(key, bytes, uploadDeadline, new Admission() {
            @Override
            public UploadOrigin origin() {
                return UploadOrigin.ANONYMOUS;
            }

            @Override
            public long growth(long requested) {
                return requested;
            }

            @Override
            public void require(long requested) {
                requireVisitorSpace(requested);
                requirePublicWindowBudget(requested);
                upload.record().ifPresent(prefix -> requireRecordBudget(prefix, requested));
                if (clientBudgets.stream().anyMatch(budget -> budget.getAvailableTokens() < megabytes(requested))) {
                    throw new TemporaryUploadLimitExceededException();
                }
            }

            @Override
            public void charge(long requested) {
                clientBudgets.forEach(budget -> budget.tryConsume(megabytes(requested)));
            }
        });
    }

    private void admit(String key, long bytes, Instant uploadDeadline, Admission admission) {
        long requested = Math.max(bytes, 0L);
        admissionLock.lock();
        try {
            admission.require(requested);
            ReservedBytes reserved = reservationRepository.sumReserved();
            long growth = admission.growth(requested);
            if (growth > 0) {
                requireTotalLimit(reserved.total() + growth);
            }
            if (!objectStorage.hasCapacityFor(reserved.inFlight() + requested)) {
                throw new StorageLimitExceededException(LOW_DISK_SPACE_MESSAGE);
            }
            reservationRepository.reserve(new StorageReservation(
                key, requested, false, uploadDeadline.plus(CONFIRMATION_GRACE), clock.instant(), admission.origin()));
            admission.charge(requested);
        } finally {
            admissionLock.unlock();
        }
    }

    private void requireTotalLimit(long pendingBytes) {
        long shortageBytes = totalShortage(pendingBytes);
        if (shortageBytes > 0) {
            throw StorageLimitExceededException.totalLimit("The storage limit of "
                + ByteFormatUtil.formatCompact(uploadLimits.maxStorageBytes()) + " has been reached", shortageBytes);
        }
    }

    private long totalShortage(long pendingBytes) {
        return uploadLimits.limitsTotalStorage()
            ? confirmedStorageTotal.bytes() + pendingBytes - uploadLimits.maxStorageBytes()
            : 0L;
    }

    private void requireVisitorSpace(long requested) {
        if (!fitsVisitorSpace(requested)) {
            throw new VisitorStorageFullException();
        }
    }

    private boolean fitsVisitorSpace(long requested) {
        return !uploadLimits.limitsVisitorStorage()
            || visitorBytesSince(Instant.EPOCH) + requested <= uploadLimits.maxVisitorBytes();
    }

    private void requirePublicWindowBudget(long requested) {
        if (visitorBytesSince(clock.instant().minus(temporaryUploadWindow)) + requested > temporaryUploadCap.toBytes()) {
            throw new TemporaryUploadLimitExceededException();
        }
    }

    private long visitorBytesSince(Instant start) {
        return unitOfWork.read(() -> reservationRepository.sumReservedBytes(UploadOrigin.ANONYMOUS)
            + storageFileRepository.sumSizeSince(UploadOrigin.ANONYMOUS, start));
    }

    private void requireRecordBudget(String recordPrefix, long requested) {
        PrefixUsage used = unitOfWork.read(() -> storageFileRepository.usageUnder(List.of(recordPrefix))
            .plus(reservationRepository.usageUnder(recordPrefix)));
        if (used.files() >= MAX_PUBLIC_FILES_PER_RECORD || used.bytes() + requested > MAX_PUBLIC_BYTES_PER_RECORD) {
            throw new RecordUploadLimitExceededException();
        }
    }

    private void requireStaffBudget(String account, long requested) {
        PrefixUsage unconfirmed = unconfirmedStaffUploads.of(account);
        if (unconfirmed.files() >= MAX_UNCONFIRMED_FILES_PER_STAFF
            || unconfirmed.bytes() + requested > MAX_UNCONFIRMED_LARGEST_FILES_PER_STAFF * uploadLimits.maxUploadBytes()) {
            throw new StaffUploadLimitExceededException();
        }
    }

    private static BucketSpec publicMegabytes(String namespace, int capacity) {
        return new BucketSpec(namespace, capacity, Duration.ofHours(6));
    }

    private static long megabytes(long requested) {
        return Math.max(1L, (requested + BYTES_PER_MEGABYTE - 1) / BYTES_PER_MEGABYTE);
    }

    private interface Admission {
        UploadOrigin origin();

        long growth(long requestedBytes);

        void require(long requestedBytes);

        void charge(long requestedBytes);
    }

    private record AuthenticatedUpload(long replacedBytes) implements Admission {
        @Override
        public UploadOrigin origin() {
            return UploadOrigin.AUTHENTICATED;
        }

        @Override
        public long growth(long requestedBytes) {
            return Math.max(requestedBytes - replacedBytes, 0L);
        }

        @Override
        public void require(long requestedBytes) {
        }

        @Override
        public void charge(long requestedBytes) {
        }
    }
}
