package com.easyrollback.forge1165.rollback;

import com.easyrollback.forge1165.EasyRollbackMod;
import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.nbt.CompoundNBT;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.server.ServerWorld;
import net.minecraft.world.storage.DimensionSavedDataManager;
import net.minecraft.world.storage.WorldSavedData;
import net.minecraftforge.common.util.Constants;

/**
 * Reflection-based hot-flush & hot-reload bridge for FTB Quests, FTB Teams,
 * Vanilla Advancements/Stats, and {@link WorldSavedData} on Forge 1.16.5.
 */
public final class ModDataHotReloadBridge {

    private ModDataHotReloadBridge() {
    }

    public static void flushBeforeBackup(MinecraftServer server, ServerWorld overworld) {
        if (server == null) {
            return;
        }
        for (ServerWorld level : server.getAllLevels()) {
            if (level != null) {
                try {
                    level.getDataStorage().save();
                } catch (Throwable t) {
                    EasyRollbackMod.LOGGER.warn("Failed to flush DimensionSavedDataManager before backup", t);
                }
            }
        }
        if (server.getPlayerList() != null) {
            for (ServerPlayerEntity player : server.getPlayerList().getPlayers()) {
                if (player == null) {
                    continue;
                }
                try {
                    player.getAdvancements().save();
                } catch (Throwable ignored) {
                }
                try {
                    player.getStats().save();
                } catch (Throwable ignored) {
                }
            }
        }
        flushFtbQuests();
        flushSingletonMethod("dev.ftb.mods.ftbteams.data.TeamManagerImpl", "INSTANCE", "saveNow");
    }

    public static void hotReloadAfterRollback(
            MinecraftServer server,
            ServerWorld overworld,
            File worldRootDir) {
        if (server == null) {
            return;
        }
        if (server.getPlayerList() != null) {
            for (ServerPlayerEntity player : new ArrayList<ServerPlayerEntity>(server.getPlayerList().getPlayers())) {
                if (player == null) {
                    continue;
                }
                try {
                    player.getAdvancements().reload(server.getAdvancements());
                    player.getAdvancements().flushDirty(player);
                } catch (Throwable t) {
                    EasyRollbackMod.LOGGER.warn("Failed to hot-reload advancements for " + player.getGameProfile().getName(), t);
                }
            }
        }
        if (overworld != null && worldRootDir != null) {
            reloadWorldSavedDataInPlace(overworld.getDataStorage(), new File(worldRootDir, "data"));
        }
        reloadFtbTeams();
        hotReloadFtbQuests(server);
    }

    @SuppressWarnings("rawtypes")
    private static void reloadWorldSavedDataInPlace(DimensionSavedDataManager storage, File dataDir) {
        if (storage == null || dataDir == null || !dataDir.isDirectory()) {
            return;
        }
        try {
            for (Field f : DimensionSavedDataManager.class.getDeclaredFields()) {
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
                        if ("easyrollback_index".equals(name)
                                || "easyrollback_permissions".equals(name)
                                || "chunks".equals(name)) {
                            continue;
                        }
                        File datFile = new File(dataDir, name + ".dat");
                        if (!datFile.isFile()) {
                            continue;
                        }
                        try {
                            FileInputStream in = new FileInputStream(datFile);
                            CompoundNBT root;
                            try {
                                root = CompressedStreamTools.readCompressed(in);
                            } finally {
                                in.close();
                            }
                            if (root != null && root.contains("data", Constants.NBT.TAG_COMPOUND)) {
                                WorldSavedData wsd = (WorldSavedData) entry.getValue();
                                wsd.load(root.getCompound("data"));
                                wsd.setDirty();
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                    break;
                }
            }
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("Failed to reload 1.16.5 WorldSavedData in-place", t);
        }
    }

    private static void flushFtbQuests() {
        try {
            Class<?> sqfClass = Class.forName("dev.ftb.mods.ftbquests.quest.ServerQuestFile");
            Object instance = getStaticField(sqfClass, "INSTANCE");
            if (instance == null) {
                return;
            }
            try {
                Method getAll = findZeroArgMethod(instance.getClass(), "getAllTeamData");
                if (getAll != null) {
                    Object col = getAll.invoke(instance);
                    if (col instanceof Iterable) {
                        for (Object td : (Iterable<?>) col) {
                            if (td != null) {
                                invokeZeroArgIfPresent(td, "markDirty");
                                invokeZeroArgIfPresent(td, "save");
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            invokeZeroArgIfPresent(instance, "saveNow");
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("FTB Quests pre-backup flush failed", t);
        }
    }

    private static void hotReloadFtbQuests(MinecraftServer server) {
        try {
            Class<?> sqfClass = Class.forName("dev.ftb.mods.ftbquests.quest.ServerQuestFile");
            Object instance = getStaticField(sqfClass, "INSTANCE");
            if (instance == null) {
                return;
            }
            setBooleanFieldIfPresent(instance, "shouldSave", false);
            clearMapFieldIfPresent(instance, "teamDataMap");

            if (!invokeLoadMethod(instance)) {
                return;
            }
            invokeZeroArgIfPresent(instance, "clearCachedData");
            setBooleanFieldIfPresent(instance, "shouldSave", false);

            if (server.getPlayerList() != null) {
                List<ServerPlayerEntity> players = new ArrayList<ServerPlayerEntity>(server.getPlayerList().getPlayers());
                syncFtbQuestsToPlayers(instance, players);
            }
            EasyRollbackMod.LOGGER.info("Hot-reloaded FTB Quests progress and synced online players.");
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("FTB Quests post-rollback hot-reload failed", t);
        }
    }

    private static void syncFtbQuestsToPlayers(Object serverQuestFile, List<ServerPlayerEntity> players) {
        boolean sentPackets = false;
        try {
            Class<?> syncQuestsMsgClass = Class.forName("dev.ftb.mods.ftbquests.net.SyncQuestsMessage");
            Object syncQuestsMsg = instantiateSingleArg(syncQuestsMsgClass, serverQuestFile);
            Method sendTo = syncQuestsMsg != null ? findSingleArgMethod(syncQuestsMsg.getClass(), "sendTo", ServerPlayerEntity.class) : null;
            if (syncQuestsMsg != null && sendTo != null) {
                for (ServerPlayerEntity player : players) {
                    if (player != null) {
                        sendTo.invoke(syncQuestsMsg, player);
                    }
                }
                sentPackets = true;
            }
        } catch (Throwable ignored) {
        }

        try {
            Method getAll = findZeroArgMethod(serverQuestFile.getClass(), "getAllTeamData");
            Class<?> syncTeamMsgClass = Class.forName("dev.ftb.mods.ftbquests.net.SyncTeamDataMessage");
            if (getAll != null) {
                Object col = getAll.invoke(serverQuestFile);
                if (col instanceof Iterable) {
                    for (Object td : (Iterable<?>) col) {
                        if (td == null) {
                            continue;
                        }
                        invokeZeroArgIfPresent(td, "clearCachedData");
                        Object msg = instantiateTeamSyncMessage(syncTeamMsgClass, td);
                        if (msg != null) {
                            Method sendTo = findSingleArgMethod(msg.getClass(), "sendTo", ServerPlayerEntity.class);
                            if (sendTo != null) {
                                for (ServerPlayerEntity player : players) {
                                    if (player != null) {
                                        sendTo.invoke(msg, player);
                                    }
                                }
                                sentPackets = true;
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        if (!sentPackets) {
            Method loginMethod = findSingleArgMethod(serverQuestFile.getClass(), "playerLoggedIn", ServerPlayerEntity.class);
            if (loginMethod != null) {
                for (ServerPlayerEntity player : players) {
                    if (player != null) {
                        try {
                            loginMethod.invoke(serverQuestFile, player);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        }
    }

    private static Object instantiateTeamSyncMessage(Class<?> msgClass, Object teamData) {
        for (Constructor<?> ctor : msgClass.getConstructors()) {
            Class<?>[] params = ctor.getParameterTypes();
            try {
                if (params.length == 1 && params[0].isInstance(teamData)) {
                    return ctor.newInstance(teamData);
                }
                if (params.length == 2 && params[0].isInstance(teamData) && params[1] == boolean.class) {
                    return ctor.newInstance(teamData, Boolean.TRUE);
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static void reloadFtbTeams() {
        try {
            Class<?> tmClass = Class.forName("dev.ftb.mods.ftbteams.data.TeamManagerImpl");
            Object instance = getStaticField(tmClass, "INSTANCE");
            if (instance != null) {
                setBooleanFieldIfPresent(instance, "shouldSave", false);
                invokeZeroArgIfPresent(instance, "load");
            }
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("FTB Teams reload warning", t);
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

    @SuppressWarnings("rawtypes")
    private static void clearMapFieldIfPresent(Object target, String fieldName) {
        Class<?> cls = target.getClass();
        while (cls != null && cls != Object.class) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                if (Map.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Map m = (Map) f.get(target);
                    if (m != null) {
                        m.clear();
                    }
                    return;
                }
            } catch (NoSuchFieldException ignored) {
            } catch (Throwable ignored) {
                return;
            }
            cls = cls.getSuperclass();
        }
    }

    private static boolean invokeLoadMethod(Object target) {
        Method zero = findZeroArgMethod(target.getClass(), "load");
        if (zero != null) {
            try {
                zero.invoke(target);
                return true;
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.warn("load() invocation failed", t);
            }
        }
        Method oneBool = findSingleArgMethod(target.getClass(), "load", boolean.class);
        if (oneBool != null) {
            try {
                oneBool.invoke(target, Boolean.FALSE);
                return true;
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.warn("load(boolean) invocation failed", t);
            }
        }
        return false;
    }

    private static void invokeZeroArgIfPresent(Object target, String methodName) {
        Method m = findZeroArgMethod(target.getClass(), methodName);
        if (m != null) {
            try {
                m.invoke(target);
            } catch (Throwable ignored) {
            }
        }
    }

    private static Method findZeroArgMethod(Class<?> cls, String name) {
        Class<?> cur = cls;
        while (cur != null && cur != Object.class) {
            try {
                Method m = cur.getDeclaredMethod(name);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            }
            cur = cur.getSuperclass();
        }
        return null;
    }

    private static Method findSingleArgMethod(Class<?> cls, String name, Class<?> argType) {
        Class<?> cur = cls;
        while (cur != null && cur != Object.class) {
            for (Method m : cur.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].isAssignableFrom(argType)) {
                    m.setAccessible(true);
                    return m;
                }
            }
            cur = cur.getSuperclass();
        }
        return null;
    }

    private static Object instantiateSingleArg(Class<?> cls, Object arg) {
        for (Constructor<?> ctor : cls.getConstructors()) {
            if (ctor.getParameterCount() == 1 && ctor.getParameterTypes()[0].isInstance(arg)) {
                try {
                    return ctor.newInstance(arg);
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }
}
