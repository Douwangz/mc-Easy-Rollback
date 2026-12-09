package com.easyrollback.forge1710.backup;

import java.io.File;
import net.minecraft.world.MinecraftException;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.storage.RegionFileCache;
import net.minecraft.world.storage.ThreadedFileIOBase;

/**
 * Forge 1.7.10 world directory resolution, disk flush, and region handle helpers.
 *
 * <p>1.7.10 constraints:
 * <ul>
 *   <li>{@code world.saveAllChunks(true, null)} queues chunk writes asynchronously onto
 *       {@link ThreadedFileIOBase#threadedIOInstance}; we must call {@code waitForFinish()}
 *       before hashing or copying {@code .mca} files.</li>
 *   <li>On Windows, {@link RegionFileCache} keeps {@code RandomAccessFile} handles open to
 *       {@code .mca} files. {@link #releaseRegionFileLocks()} must be called on the main
 *       server thread immediately before replacing {@code .mca} files during rollback.</li>
 * </ul>
 */
public final class Forge1710WorldStorageHelper {

    private static final String BACKUP_ROOT_FOLDER = "easyrollback_backups";

    private Forge1710WorldStorageHelper() {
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
        boolean prevLevelSaving = world.levelSaving;
        world.levelSaving = false;
        try {
            world.saveAllChunks(true, null);
        } finally {
            world.levelSaving = prevLevelSaving;
        }
        ThreadedFileIOBase.threadedIOInstance.waitForFinish();
    }

    public static void releaseRegionFileLocks() {
        RegionFileCache.clearRegionFileReferences();
    }
}
