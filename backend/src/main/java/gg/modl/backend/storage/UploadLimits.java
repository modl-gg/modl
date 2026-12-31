package gg.modl.backend.storage;

public interface UploadLimits {
    long BYTES_PER_MB = 1024L * 1024;
    long BYTES_PER_GB = 1024L * BYTES_PER_MB;

    long maxUploadBytes();

    long maxStorageBytes();

    long maxVisitorBytes();

    default boolean limitsTotalStorage() {
        return maxStorageBytes() > 0;
    }

    default boolean limitsVisitorStorage() {
        return maxVisitorBytes() > 0;
    }

    static UploadLimits of(long maxUploadMb, long maxStorageGb, long maxVisitorGb) {
        return new UploadLimits() {
            @Override
            public long maxUploadBytes() {
                return maxUploadMb * BYTES_PER_MB;
            }

            @Override
            public long maxStorageBytes() {
                return maxStorageGb * BYTES_PER_GB;
            }

            @Override
            public long maxVisitorBytes() {
                return maxVisitorGb * BYTES_PER_GB;
            }
        };
    }
}
