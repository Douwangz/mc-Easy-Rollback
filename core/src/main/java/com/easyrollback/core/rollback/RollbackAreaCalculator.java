package com.easyrollback.core.rollback;

/**
 * Pure-Java helper for converting chunk coordinates to region MCA filenames.
 */
public final class RollbackAreaCalculator {

    private RollbackAreaCalculator() {
    }

    public static String getMcaFileName(int chunkX, int chunkZ) {
        return "r." + (chunkX >> 5) + "." + (chunkZ >> 5) + ".mca";
    }
}
