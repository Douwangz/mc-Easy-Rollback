package com.easyrollback.forge1165.backup;

import com.easyrollback.forge1165.EasyRollbackMod;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.io.File;
import java.lang.reflect.Field;
import java.util.Iterator;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.chunk.storage.RegionFile;
import net.minecraft.world.chunk.storage.RegionFileCache;
import net.minecraft.world.server.ServerWorld;
import net.minecraft.world.storage.FolderName;

/**
 * Forge 1.16.5 world directory resolution, disk flush, and Windows-safe {@link RegionFileCache} handle release.
 */
public final class Forge1165WorldStorageHelper {

    private static final String BACKUP_ROOT_FOLDER = "easyrollback_backups";

    private Forge1165WorldStorageHelper() {
    }

    public static File getWorldRootDir(MinecraftServer server) {
        if (server == null) {
            return null;
        }
        return server.getWorldPath(FolderName.ROOT).toFile();
    }

    public static File getDimensionRegionDir(ServerWorld world) {
        if (world == null || world.getServer() == null) {
            return null;
        }
        File worldRoot = getWorldRootDir(world.getServer());
        if (worldRoot == null) {
            return null;
        }
        File dimFolder = world.dimension().location().getPath().equals("overworld")
                && world.dimension().location().getNamespace().equals("minecraft")
                ? worldRoot
                : net.minecraft.world.DimensionType.getStorageFolder(world.dimension(), worldRoot);
        return new File(dimFolder, "region");
    }

    public static File getBackupRootDir(MinecraftServer server) {
        File worldRoot = getWorldRootDir(server);
        return worldRoot != null ? new File(worldRoot, BACKUP_ROOT_FOLDER) : null;
    }

    public static void flushWorldToDisk(ServerWorld world) {
        if (world == null) {
            return;
        }
        boolean prevNoSave = world.noSave;
        world.noSave = false;
        try {
            world.save(null, true, false);
        } finally {
            world.noSave = prevNoSave;
        }
    }

    /**
     * Closes cached {@link RegionFile} handles on {@code world}'s chunk storage via reflection
     * so Windows allows replacing unloaded {@code .mca} files cleanly during whole-world rollback.
     */
    public static void releaseRegionFileLocks(ServerWorld world) {
        if (world == null || world.getChunkSource() == null || world.getChunkSource().chunkMap == null) {
            return;
        }
        try {
            Object chunkLoader = world.getChunkSource().chunkMap;
            closeRegionCacheRecursive(chunkLoader, 0);
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("Could not fully release 1.16.5 RegionFileCache locks", t);
        }
    }

    @SuppressWarnings("rawtypes")
    private static void closeRegionCacheRecursive(Object target, int depth) throws Exception {
        if (target == null || depth > 3) {
            return;
        }
        Class<?> cls = target.getClass();
        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                f.setAccessible(true);
                Object val = f.get(target);
                if (val instanceof RegionFileCache) {
                    closeRegionFileCache((RegionFileCache) val);
                } else if (val != null && val.getClass().getName().contains("IOWorker")) {
                    closeRegionCacheRecursive(val, depth + 1);
                }
            }
            cls = cls.getSuperclass();
        }
    }

    @SuppressWarnings("rawtypes")
    private static void closeRegionFileCache(RegionFileCache cache) throws Exception {
        for (Field f : RegionFileCache.class.getDeclaredFields()) {
            if (Long2ObjectLinkedOpenHashMap.class.isAssignableFrom(f.getType())) {
                f.setAccessible(true);
                Long2ObjectLinkedOpenHashMap map = (Long2ObjectLinkedOpenHashMap) f.get(cache);
                if (map != null) {
                    Iterator<?> it = map.values().iterator();
                    while (it.hasNext()) {
                        Object rfObj = it.next();
                        if (rfObj instanceof RegionFile) {
                            try {
                                ((RegionFile) rfObj).close();
                            } catch (Exception ignored) {
                            }
                        }
                    }
                    map.clear();
                }
            }
        }
    }
}
