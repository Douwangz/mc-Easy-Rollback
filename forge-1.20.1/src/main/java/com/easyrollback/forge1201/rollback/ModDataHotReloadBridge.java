package com.easyrollback.forge1201.rollback;

import com.easyrollback.forge1201.EasyRollbackMod;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;

/**
 * Reflection-based hot-flush & hot-reload bridge for third-party progression mods
 * (FTB Quests, FTB Teams, FTB Chunks), Vanilla Advancements/Stats, and {@link SavedData}.
 *
 * <p>Has zero hard compile-time dependencies: every third-party hook silently no-ops
 * if that mod is not installed in the modpack.
 */
public final class ModDataHotReloadBridge {

    private ModDataHotReloadBridge() {
    }

    public static void flushBeforeBackup(MinecraftServer server, ServerLevel overworld) {
        if (server == null) {
            return;
        }
        // 1. Flush SavedData (data/*.dat) across all loaded levels
        for (ServerLevel level : server.getAllLevels()) {
            if (level != null) {
                try {
                    level.getDataStorage().save();
                } catch (Throwable t) {
                    EasyRollbackMod.LOGGER.warn("Failed to flush DimensionDataStorage before backup", t);
                }
            }
        }

        // 2. Flush online players' vanilla advancements & statistics
        if (server.getPlayerList() != null) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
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

        // 3. Flush FTB Quests (dev.ftb.mods.ftbquests.quest.ServerQuestFile)
        flushFtbQuests();

        // 4. Flush FTB Teams (dev.ftb.mods.ftbteams.data.TeamManagerImpl)
        flushSingletonMethod("dev.ftb.mods.ftbteams.data.TeamManagerImpl", "INSTANCE", "saveNow");
    }

    public static void hotReloadAfterRollback(
            MinecraftServer server,
            ServerLevel overworld,
            File worldRootDir) {
        if (server == null) {
            return;
        }

        // 1. Hot-reload Vanilla Advancements for all online players & sync immediately to clients
        if (server.getPlayerList() != null) {
            for (ServerPlayer player : new ArrayList<ServerPlayer>(server.getPlayerList().getPlayers())) {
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

        // 2. Evict stale third-party SavedData entries from DimensionDataStorage cache
        // (strictly preserving Easy Rollback's own index/permissions & vanilla core data)
        if (overworld != null) {
            evictThirdPartySavedDataCache(overworld.getDataStorage());
        }

        // 3. Hot-reload FTB Teams (if installed) before FTB Quests
        reloadFtbTeams();

        // 4. Hot-reload FTB Quests & push fresh quest progress packets to all online players
        hotReloadFtbQuests(server);
    }

    private static void flushFtbQuests() {
        try {
            Class<?> sqfClass = Class.forName("dev.ftb.mods.ftbquests.quest.ServerQuestFile");
            Object instance = getStaticField(sqfClass, "INSTANCE");
            if (instance == null) {
                return;
            }
            // Mark all TeamData dirty or force-save each TeamData so latest progress is flushed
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
            // FTB Quests not installed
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

            // Prevent FTB Quests from overwriting restored disk files with stale in-memory state
            setBooleanFieldIfPresent(instance, "shouldSave", false);
            clearMapFieldIfPresent(instance, "teamDataMap");

            // Reload quest file & team progress (.snbt) from restored world folder
            boolean loaded = invokeLoadMethod(instance);
            if (!loaded) {
                EasyRollbackMod.LOGGER.warn("Could not find compatible load() method on FTB Quests ServerQuestFile");
                return;
            }
            invokeZeroArgIfPresent(instance, "clearCachedData");
            setBooleanFieldIfPresent(instance, "shouldSave", false);

            // Sync reloaded quest definitions & team progress to every online player's client
            if (server.getPlayerList() != null) {
                List<ServerPlayer> players = new ArrayList<ServerPlayer>(server.getPlayerList().getPlayers());
                syncFtbQuestsToPlayers(instance, players);
            }
            EasyRollbackMod.LOGGER.info("Hot-reloaded FTB Quests progress and synced online players.");
        } catch (ClassNotFoundException ignored) {
            // FTB Quests not installed
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("FTB Quests post-rollback hot-reload failed", t);
        }
    }

    private static void syncFtbQuestsToPlayers(Object serverQuestFile, List<ServerPlayer> players) {
        // Strategy 1: Direct SyncQuestsMessage + SyncTeamDataMessage (works across FTB Quests 1.16.5 - 1.20.1)
        boolean sentPackets = false;
        try {
            Class<?> syncQuestsMsgClass = Class.forName("dev.ftb.mods.ftbquests.net.SyncQuestsMessage");
            Object syncQuestsMsg = instantiateSingleArg(syncQuestsMsgClass, serverQuestFile);
            Method sendTo = syncQuestsMsg != null ? findSingleArgMethod(syncQuestsMsg.getClass(), "sendTo", ServerPlayer.class) : null;
            if (syncQuestsMsg != null && sendTo != null) {
                for (ServerPlayer player : players) {
                    if (player != null) {
                        sendTo.invoke(syncQuestsMsg, player);
                    }
                }
                sentPackets = true;
            }
        } catch (Throwable ignored) {
        }

        // Sync every TeamData to online players via SyncTeamDataMessage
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
                            Method sendTo = findSingleArgMethod(msg.getClass(), "sendTo", ServerPlayer.class);
                            if (sendTo != null) {
                                for (ServerPlayer player : players) {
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

        // Strategy 2: Also invoke playerLoggedIn(ServerPlayer) if that exact signature exists
        if (!sentPackets) {
            Method loginMethod = findSingleArgMethod(serverQuestFile.getClass(), "playerLoggedIn", ServerPlayer.class);
            if (loginMethod != null) {
                for (ServerPlayer player : players) {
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

    @SuppressWarnings("rawtypes")
    private static void evictThirdPartySavedDataCache(DimensionDataStorage storage) {
        if (storage == null) {
            return;
        }
        try {
            for (Field f : DimensionDataStorage.class.getDeclaredFields()) {
                if (Map.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Map map = (Map) f.get(storage);
                    if (map == null) {
                        continue;
                    }
                    Iterator it = map.entrySet().iterator();
                    while (it.hasNext()) {
                        Map.Entry entry = (Map.Entry) it.next();
                        Object keyObj = entry.getKey();
                        if (!(keyObj instanceof String)) {
                            continue;
                        }
                        String key = (String) keyObj;
                        if (isProtectedSavedDataKey(key)) {
                            continue;
                        }
                        if (entry.getValue() instanceof SavedData) {
                            it.remove();
                        }
                    }
                    break;
                }
            }
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("Failed to refresh DimensionDataStorage cache", t);
        }
    }

    private static boolean isProtectedSavedDataKey(String key) {
        if (key == null) {
            return true;
        }
        return key.equals("easyrollback_index")
                || key.equals("easyrollback_permissions")
                || key.equals("chunks")
                || key.equals("raids")
                || key.equals("scoreboard")
                || key.equals("idcounts");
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
