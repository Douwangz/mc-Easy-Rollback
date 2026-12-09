package com.easyrollback.core.model;

/**
 * Defines whether a backup covers the entire world save or a partial chunk region.
 */
public enum BackupScope {
    WHOLE_WORLD,
    PARTIAL_CHUNKS,
    PER_DIMENSION;

    public static BackupScope fromName(String name) {
        if ("PARTIAL_CHUNKS".equalsIgnoreCase(name)) {
            return PARTIAL_CHUNKS;
        }
        if ("PER_DIMENSION".equalsIgnoreCase(name)) {
            return PER_DIMENSION;
        }
        return WHOLE_WORLD;
    }
}
