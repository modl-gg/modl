package gg.modl.backend.storage;

@FunctionalInterface
public interface StorageWriteTarget {
    ObjectStorage writeTarget();
}
