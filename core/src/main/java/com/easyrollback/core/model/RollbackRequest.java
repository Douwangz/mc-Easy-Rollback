package com.easyrollback.core.model;

/**
 * Version-independent rollback request payload.
 */
public final class RollbackRequest {

    private final String backupId;
    private final int dimensionId;
    private final int minChunkX;
    private final int maxChunkX;
    private final int minChunkZ;
    private final int maxChunkZ;
    private final boolean fullDimension;

    public RollbackRequest(
            String backupId,
            int dimensionId,
            int minChunkX,
            int maxChunkX,
            int minChunkZ,
            int maxChunkZ,
            boolean fullDimension) {
        this.backupId = backupId != null ? backupId : "";
        this.dimensionId = dimensionId;
        this.minChunkX = Math.min(minChunkX, maxChunkX);
        this.maxChunkX = Math.max(minChunkX, maxChunkX);
        this.minChunkZ = Math.min(minChunkZ, maxChunkZ);
        this.maxChunkZ = Math.max(minChunkZ, maxChunkZ);
        this.fullDimension = fullDimension;
    }

    public String getBackupId() {
        return backupId;
    }

    public int getDimensionId() {
        return dimensionId;
    }

    public int getMinChunkX() {
        return minChunkX;
    }

    public int getMaxChunkX() {
        return maxChunkX;
    }

    public int getMinChunkZ() {
        return minChunkZ;
    }

    public int getMaxChunkZ() {
        return maxChunkZ;
    }

    public boolean isFullDimension() {
        return fullDimension;
    }
}
