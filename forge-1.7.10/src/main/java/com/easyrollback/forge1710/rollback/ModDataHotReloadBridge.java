package com.easyrollback.forge1710.rollback;

import com.easyrollback.forge1710.EasyRollbackMod;
import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.MapStorage;
import net.minecraftforge.common.util.Constants;

/**
 * Reflection-based hot-flush & hot-reload bridge for Better Questing (GTNH / 1.7.10),
 * Hardcore Questing Mode (HQM), and {@link WorldSavedData} on Forge 1.7.10.
 */
public final class ModDataHotReloadBridge {

    private ModDataHotReloadBridge() {
    }

    public static void flushBeforeBackup(MinecraftServer server, WorldServer overworld) {
        if (overworld != null) {
            try {
                if (overworld.mapStorage != null) {
                    overworld.mapStorage.saveAllData();
                }
                if (overworld.perWorldStorage != null) {
                    overworld.perWorldStorage.saveAllData();
                }
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.warn("Failed to flush 1.7.10 MapStorage before backup", t);
            }
        }
        // Better Questing (including GTNH BetterQuesting Unofficial)
        flushSingletonMethod("betterquesting.handlers.SaveLoadHandler", "INSTANCE", "saveDatabases");
        // Hardcore Questing Mode (HQM)
        try {
            Class<?> hqm = Class.forName("hardcorequesting.quests.QuestingData");
            for (Method m : hqm.getDeclaredMethods()) {
                if ("saveState".equals(m.getName()) && m.getParameterTypes().length == 0) {
                    m.setAccessible(true);
                    m.invoke(null);
                    break;
                }
            }
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable ignored) {
        }
    }

    public static void hotReloadAfterRollback(
            MinecraftServer server,
            WorldServer overworld,
            File worldRootDir) {
        // 1. Reload cached WorldSavedData in-place from restored data/*.dat
        if (overworld != null && worldRootDir != null) {
            File dataDir = new File(worldRootDir, "data");
            reloadMapStorageInPlace(overworld.mapStorage, dataDir);
            reloadMapStorageInPlace(overworld.perWorldStorage, dataDir);
        }

        // 2. Hot-reload Better Questing (GTNH / 1.7.10) & broadcast progress sync to clients
        hotReloadBetterQuesting(server);
    }

    @SuppressWarnings("rawtypes")
    private static void reloadMapStorageInPlace(MapStorage storage, File dataDir) {
        if (storage == null || dataDir == null || !dataDir.isDirectory()) {
            return;
        }
        try {
            for (Field f : MapStorage.class.getDeclaredFields()) {
                if (Map.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Map map = (Map) f.get(storage);
                    if (map == null) {
                        continue;
                    }
                    for (Object obj : map.entrySet()) {
                        Map.Entry entry = (Map.Entry) obj;
                        if (!(entry.getKey() instanceof String) || !(entry.getValue() instanceof WorldSavedData)) {
                            continue;
                        }
                        String name = (String) entry.getKey();
                        if ("easyrollback_index".equals(name) || "easyrollback_permissions".equals(name)) {
                            continue;
                        }
                        File datFile = new File(dataDir, name + ".dat");
                        if (!datFile.isFile()) {
                            continue;
                        }
                        try {
                            FileInputStream in = new FileInputStream(datFile);
                            NBTTagCompound root;
                            try {
                                root = CompressedStreamTools.readCompressed(in);
                            } finally {
                                in.close();
                            }
                            if (root != null && root.hasKey("data", Constants.NBT.TAG_COMPOUND)) {
                                WorldSavedData wsd = (WorldSavedData) entry.getValue();
                                wsd.readFromNBT(root.getCompoundTag("data"));
                                wsd.markDirty();
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                    break;
                }
            }
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("Failed to reload 1.7.10 WorldSavedData in-place", t);
        }
    }

    private static void hotReloadBetterQuesting(MinecraftServer server) {
        try {
            Class<?> slhClass = Class.forName("betterquesting.handlers.SaveLoadHandler");
            Object instance = getStaticField(slhClass, "INSTANCE");
            if (instance == null) {
                return;
            }
            Method loadWithServer = findSingleArgMethod(instance.getClass(), "loadDatabases", MinecraftServer.class);
            if (loadWithServer != null) {
                loadWithServer.invoke(instance, server);
            } else {
                invokeZeroArgIfPresent(instance, "loadDatabases");
            }
            // Broadcast reloaded quest progress to all online clients (BQ2 / BQ3 / GTNH BQU)
            try {
                Class<?> netQuestSync = Class.forName("betterquesting.network.handlers.NetQuestSync");
                for (Method m : netQuestSync.getDeclaredMethods()) {
                    if ("sendSync".equals(m.getName()) && m.getParameterTypes().length == 4) {
                        m.setAccessible(true);
                        m.invoke(null, null, null, Boolean.TRUE, Boolean.TRUE);
                        break;
                    }
                }
            } catch (Throwable ignored) {
            }
            EasyRollbackMod.LOGGER.info("Hot-reloaded Better Questing 1.7.10 progress.");
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("Better Questing 1.7.10 hot-reload warning", t);
        }
    }

    private static void flushSingletonMethod(String className, String instanceField, String methodName) {
        try {
            Class<?> cls = Class.forName(className);
            Object instance = getStaticField(cls, instanceField);
            if (instance != null) {
                invokeZeroArgIfPresent(instance, methodName);
            }
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable ignored) {
        }
    }

    private static Object getStaticField(Class<?> cls, String fieldName) {
        try {
            Field f = cls.getDeclaredField(fieldName);
            f.setAccessible(true);
            return f.get(null);
        } catch (Throwable t) {
            try {
                Field f = cls.getField(fieldName);
                return f.get(null);
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    private static void invokeZeroArgIfPresent(Object target, String methodName) {
        Class<?> cur = target.getClass();
        while (cur != null && cur != Object.class) {
            try {
                Method m = cur.getDeclaredMethod(methodName);
                m.setAccessible(true);
                m.invoke(target);
                return;
            } catch (NoSuchMethodException ignored) {
            } catch (Throwable ignored) {
                return;
            }
            cur = cur.getSuperclass();
        }
    }

    private static Method findSingleArgMethod(Class<?> cls, String name, Class<?> argType) {
        Class<?> cur = cls;
        while (cur != null && cur != Object.class) {
            for (Method m : cur.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterTypes().length == 1
                        && m.getParameterTypes()[0].isAssignableFrom(argType)) {
                    m.setAccessible(true);
                    return m;
                }
            }
            cur = cur.getSuperclass();
        }
        return null;
    }
}
