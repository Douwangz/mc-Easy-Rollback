package com.easyrollback.forge1122.backup;

import java.io.File;
import net.minecraft.world.MinecraftException;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.storage.RegionFileCache;
import net.minecraft.world.storage.ThreadedFileIOBase;

/**
 * Forge 1.12.2 world directory resolution, disk flush, and region handle helpers.
 */
public final class Forge1122WorldStorageHelper {

    private static final String BACKUP_ROOT_FOLDER = "easyrollback_backups";

    private Forge1122WorldStorageHelper() {
    }

    public static File getWorldRootDir(WorldServer world) {
        if (world == null || world.getSaveHandler() == null) {
            return null;
        }
        return world.getSaveHandler().getWorldDirectory();
    }

    public static File getDimensionRegionDir(WorldServer world) {
        File worldRoot = getWorldRootDir(world);
        if (worldRoot == null || world.provider == null) {
            return null;
        }
        String subFolder = world.provider.getSaveFolder();
        File dimDir = (subFolder == null || subFolder.isEmpty())
                ? worldRoot
                : new File(worldRoot, subFolder);
        return new File(dimDir, "region");
    }

    public static File getBackupRootDir(WorldServer world) {
        File worldRoot = getWorldRootDir(world);
        return worldRoot != null ? new File(worldRoot, BACKUP_ROOT_FOLDER) : null;
    }

    public static void flushWorldToDisk(WorldServer world) throws MinecraftException, InterruptedException {
        boolean prevDisable = world.disableLevelSaving;
        world.disableLevelSaving = false;
        try {
            world.saveAllChunks(true, null);
        } finally {
            world.disableLevelSaving = prevDisable;
        }
        ThreadedFileIOBase.getThreadedIOInstance().waitForFinish();
    }

    public static void releaseRegionFileLocks() {
        RegionFileCache.clearRegionFileReferences();
    }
}
