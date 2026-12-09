package com.easyrollback.forge1201.backup;

import com.easyrollback.core.model.BackupMetadata;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.server.ServerLifecycleHooks;

public final class DimensionIdMapper {

    private static final Map<ResourceLocation, Integer> LOC_TO_ID = new ConcurrentHashMap<ResourceLocation, Integer>();
    private static final Map<Integer, ResourceKey<Level>> ID_TO_KEY = new ConcurrentHashMap<Integer, ResourceKey<Level>>();

    static {
        registerBuiltin(Level.OVERWORLD, 0);
        registerBuiltin(Level.NETHER, -1);
        registerBuiltin(Level.END, 1);
    }

    private DimensionIdMapper() {
    }

    private static void registerBuiltin(ResourceKey<Level> key, int id) {
        LOC_TO_ID.put(key.location(), Integer.valueOf(id));
        ID_TO_KEY.put(Integer.valueOf(id), key);
    }

    public static int toInt(ResourceKey<Level> key) {
        if (key == null) {
            return 0;
        }
        if (Level.OVERWORLD.equals(key)) {
            return 0;
        }
        if (Level.NETHER.equals(key)) {
            return -1;
        }
        if (Level.END.equals(key)) {
            return 1;
        }
        ResourceLocation loc = key.location();
        Integer cached = LOC_TO_ID.get(loc);
        if (cached != null) {
            return cached.intValue();
        }
        int candidate = loc.toString().hashCode();
        while (candidate == 0 || candidate == -1 || candidate == 1
                || candidate == BackupMetadata.WHOLE_WORLD_DIM_ID
                || ID_TO_KEY.containsKey(Integer.valueOf(candidate))) {
            candidate++;
        }
        LOC_TO_ID.put(loc, Integer.valueOf(candidate));
        ID_TO_KEY.put(Integer.valueOf(candidate), key);
        return candidate;
    }

    public static ServerLevel getLevel(MinecraftServer server, int dimId) {
        if (server == null) {
            return null;
        }
        if (dimId == 0) {
            return server.getLevel(Level.OVERWORLD);
        }
        if (dimId == -1) {
            return server.getLevel(Level.NETHER);
        }
        if (dimId == 1) {
            return server.getLevel(Level.END);
        }
        ResourceKey<Level> key = ID_TO_KEY.get(Integer.valueOf(dimId));
        if (key != null) {
            return server.getLevel(key);
        }
        for (ServerLevel w : server.getAllLevels()) {
            if (toInt(w.dimension()) == dimId) {
                return w;
            }
        }
        return null;
    }

    public static ServerLevel getOverworld() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server != null ? server.getLevel(Level.OVERWORLD) : null;
    }

    public static ResourceKey<Level> fromLocationString(String locStr) {
        if (locStr == null || locStr.isEmpty()) {
            return Level.OVERWORLD;
        }
        ResourceLocation rl = ResourceLocation.tryParse(locStr);
        if (rl == null) {
            return Level.OVERWORLD;
        }
        return ResourceKey.create(Registries.DIMENSION, rl);
    }
}
