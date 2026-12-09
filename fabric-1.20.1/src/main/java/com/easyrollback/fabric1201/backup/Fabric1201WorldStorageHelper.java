package com.easyrollback.fabric1201.backup;

import com.easyrollback.fabric1201.EasyRollbackFabricMod;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;

public final class Fabric1201WorldStorageHelper {

    private static final String BACKUP_ROOT_FOLDER = "easyrollback_backups";

    private Fabric1201WorldStorageHelper() {
    }

    public static File getWorldRootDir(MinecraftServer server) {
        if (server == null) {
            return null;
        }
        return server.getWorldPath(LevelResource.ROOT).toFile();
    }

    public static File getDimensionDir(ServerLevel level) {
        if (level == null || level.getServer() == null) {
            return null;
        }
        File worldRoot = getWorldRootDir(level.getServer());
        if (worldRoot == null) {
            return null;
        }
        return DimensionType.getStorageFolder(level.dimension(), worldRoot.toPath()).toFile();
    }

    public static File getDimensionRegionDir(ServerLevel level) {
        File dimDir = getDimensionDir(level);
        return dimDir != null ? new File(dimDir, "region") : null;
    }

    public static File getDimensionEntitiesDir(ServerLevel level) {
        File dimDir = getDimensionDir(level);
        return dimDir != null ? new File(dimDir, "entities") : null;
    }

    public static File getDimensionPoiDir(ServerLevel level) {
        File dimDir = getDimensionDir(level);
        return dimDir != null ? new File(dimDir, "poi") : null;
    }

    public static File getBackupRootDir(MinecraftServer server) {
        File worldRoot = getWorldRootDir(server);
        return worldRoot != null ? new File(worldRoot, BACKUP_ROOT_FOLDER) : null;
    }

    public static void flushWorldToDisk(ServerLevel level) {
        if (level == null) {
            return;
        }
        boolean prevNoSave = level.noSave;
        level.noSave = false;
        try {
            level.save(null, true, false);
        } finally {
            level.noSave = prevNoSave;
        }
    }

    public static void releaseRegionFileLocks(ServerLevel level) {
        if (level == null || level.getChunkSource() == null) {
            return;
        }
        try {
            closeRegionCacheRecursive(level.getChunkSource().chunkMap, 0);
            closeRegionCacheRecursive(level, 1);
        } catch (Throwable t) {
            EasyRollbackFabricMod.LOGGER.warn("Could not fully release 1.20.1 RegionFileStorage locks", t);
        }
    }

    private static void closeRegionCacheRecursive(Object target, int depth) throws Exception {
        if (target == null || depth > 4) {
            return;
        }
        Class<?> cls = target.getClass();
        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                f.setAccessible(true);
                Object val = f.get(target);
                if (val instanceof RegionFileStorage) {
                    closeRegionFileStorage((RegionFileStorage) val);
                } else if (val != null && (val.getClass().getName().contains("IOWorker")
                        || val.getClass().getName().contains("EntityStorage")
                        || val.getClass().getName().contains("PersistentEntitySectionManager"))) {
                    closeRegionCacheRecursive(val, depth + 1);
                }
            }
            cls = cls.getSuperclass();
        }
    }

    @SuppressWarnings("rawtypes")
    private static void closeRegionFileStorage(RegionFileStorage storage) throws Exception {
        for (Field f : RegionFileStorage.class.getDeclaredFields()) {
            if (Long2ObjectLinkedOpenHashMap.class.isAssignableFrom(f.getType())) {
                f.setAccessible(true);
                Long2ObjectLinkedOpenHashMap map = (Long2ObjectLinkedOpenHashMap) f.get(storage);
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

    public static void copyMcaFolder(File srcDir, File destDir) throws IOException {
        if (srcDir == null || !srcDir.isDirectory() || destDir == null) {
            return;
        }
        File[] files = srcDir.listFiles();
        if (files == null) {
            return;
        }
        if (!destDir.exists() && !destDir.mkdirs()) {
            throw new IOException("Failed to create directory: " + destDir.getAbsolutePath());
        }
        for (File f : files) {
            if (f.isFile() && f.getName().endsWith(".mca")) {
                Files.copy(f.toPath(), new File(destDir, f.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }
}
