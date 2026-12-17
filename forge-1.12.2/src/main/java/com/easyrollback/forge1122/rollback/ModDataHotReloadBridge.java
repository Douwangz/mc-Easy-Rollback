package com.easyrollback.forge1122.rollback;

import com.easyrollback.forge1122.EasyRollbackMod;
import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;
import net.minecraftforge.common.util.Constants;

/**
 * Reflection-based hot-flush & hot-reload bridge for FTB Quests (1.12.2), Better Questing,
 * Vanilla Advancements/Stats, and {@link WorldSavedData} on Forge 1.12.2.
 */
public final class ModDataHotReloadBridge {

    private ModDataHotReloadBridge() {
    }

    public static void flushBeforeBackup(MinecraftServer server, WorldServer overworld) {
        if (overworld != null) {
            try {
                if (overworld.getMapStorage() != null) {
                    overworld.getMapStorage().saveAllData();
                }
                if (overworld.getPerWorldStorage() != null) {
                    overworld.getPerWorldStorage().saveAllData();
                }
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.warn("Failed to flush MapStorage before backup", t);
            }
        }
        if (server != null && server.getPlayerList() != null) {
            for (EntityPlayerMP player : server.getPlayerList().getPlayers()) {
                if (player == null) {
                    continue;
                }
                try {
                    player.getAdvancements().save();
                } catch (Throwable ignored) {
                }
                try {
                    player.getStatFile().saveStatFile();
                } catch (Throwable ignored) {
                }
            }
        }
        // FTB Quests 1.12.2
        flushSingletonMethod("com.feed_the_beast.ftbquests.quest.ServerQuestFile", "INSTANCE", "saveNow");
        // Better Questing 1.12.2
        flushSingletonMethod("betterquesting.handlers.SaveLoadHandler", "INSTANCE", "saveDatabases");
    }

    public static void hotReloadAfterRollback(
            MinecraftServer server,
            WorldServer overworld,
            File worldRootDir) {
        // 1. Hot-reload Vanilla Advancements
        if (server != null && server.getPlayerList() != null) {
            for (EntityPlayerMP player : new ArrayList<EntityPlayerMP>(server.getPlayerList().getPlayers())) {
                if (player == null) {
                    continue;
                }
                try {
                    player.getAdvancements().reload();
                    player.getAdvancements().flushDirty(player);
                } catch (Throwable t) {
                    EasyRollbackMod.LOGGER.warn("Failed to hot-reload advancements for " + player.getName(), t);
                }
            }
        }

        // 2. Reload cached WorldSavedData in-place from restored data/*.dat
        if (overworld != null && worldRootDir != null) {
            File dataDir = new File(worldRootDir, "data");
            reloadMapStorageInPlace(overworld.getMapStorage(), dataDir);
            reloadMapStorageInPlace(overworld.getPerWorldStorage(), dataDir);
        }

        // 3. Hot-reload FTB Quests 1.12.2
        hotReloadFtbQuests1122(server);

        // 4. Hot-reload Better Questing 1.12.2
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
            EasyRollbackMod.LOGGER.warn("Failed to reload 1.12.2 WorldSavedData in-place", t);
        }
    }

    private static void hotReloadFtbQuests1122(MinecraftServer server) {
        try {
            Class<?> sqfClass = Class.forName("com.feed_the_beast.ftbquests.quest.ServerQuestFile");
            Object instance = getStaticField(sqfClass, "INSTANCE");
            if (instance == null) {
                return;
            }
            setBooleanFieldIfPresent(instance, "shouldSave", false);
            invokeZeroArgIfPresent(instance, "load");
            invokeZeroArgIfPresent(instance, "clearCachedData");
            invokeZeroArgIfPresent(instance, "refreshIDMap");
            if (server != null && server.getPlayerList() != null) {
                Method syncMethod = findSingleArgMethod(instance.getClass(), "playerLoggedIn", EntityPlayerMP.class);
                if (syncMethod != null) {
                    for (EntityPlayerMP p : server.getPlayerList().getPlayers()) {
                        if (p != null) {
                            try {
                                syncMethod.invoke(instance, p);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
            }
            EasyRollbackMod.LOGGER.info("Hot-reloaded FTB Quests 1.12.2 progress.");
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("FTB Quests 1.12.2 hot-reload warning", t);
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
            // Sync reloaded Better Questing progress to all online clients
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
            EasyRollbackMod.LOGGER.info("Hot-reloaded Better Questing progress.");
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("Better Questing hot-reload warning", t);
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

    private static void setBooleanFieldIfPresent(Object target, String fieldName, boolean value) {
        Class<?> cls = target.getClass();
        while (cls != null && cls != Object.class) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                if (f.getType() == boolean.class) {
                    f.setAccessible(true);
                    f.setBoolean(target, value);
                    return;
                }
            } catch (NoSuchFieldException ignored) {
            } catch (Throwable ignored) {
                return;
            }
            cls = cls.getSuperclass();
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
