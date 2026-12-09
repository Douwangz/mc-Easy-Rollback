package com.easyrollback.forge1165.backup;

import com.easyrollback.core.model.BackupMetadata;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RegistryKey;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.registry.Registry;
import net.minecraft.world.World;
import net.minecraft.world.server.ServerWorld;
import net.minecraftforge.fml.server.ServerLifecycleHooks;

/**
 * Deterministic bidirectional mapping between 1.16.5 {@link RegistryKey<World>} and
 * integer dimension IDs used by the version-independent {@code core} module.
 */
public final class DimensionIdMapper {

    private static final Map<ResourceLocation, Integer> LOC_TO_ID = new ConcurrentHashMap<ResourceLocation, Integer>();
    private static final Map<Integer, RegistryKey<World>> ID_TO_KEY = new ConcurrentHashMap<Integer, RegistryKey<World>>();

    static {
        registerBuiltin(World.OVERWORLD, 0);
        registerBuiltin(World.NETHER, -1);
        registerBuiltin(World.END, 1);
    }

    private DimensionIdMapper() {
    }

    private static void registerBuiltin(RegistryKey<World> key, int id) {
        LOC_TO_ID.put(key.location(), Integer.valueOf(id));
        ID_TO_KEY.put(Integer.valueOf(id), key);
    }

    public static int toInt(RegistryKey<World> key) {
        if (key == null) {
            return 0;
        }
        if (World.OVERWORLD.equals(key)) {
            return 0;
        }
        if (World.NETHER.equals(key)) {
            return -1;
        }
        if (World.END.equals(key)) {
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

    public static ServerWorld getWorld(MinecraftServer server, int dimId) {
        if (server == null) {
            return null;
        }
        if (dimId == 0) {
            return server.getLevel(World.OVERWORLD);
        }
        if (dimId == -1) {
            return server.getLevel(World.NETHER);
        }
        if (dimId == 1) {
            return server.getLevel(World.END);
        }
        RegistryKey<World> key = ID_TO_KEY.get(Integer.valueOf(dimId));
        if (key != null) {
            return server.getLevel(key);
        }
        for (ServerWorld w : server.getAllLevels()) {
            if (toInt(w.dimension()) == dimId) {
                return w;
            }
        }
        return null;
    }

    public static ServerWorld getOverworld() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server != null ? server.getLevel(World.OVERWORLD) : null;
    }

    public static RegistryKey<World> fromLocationString(String locStr) {
        if (locStr == null || locStr.isEmpty()) {
            return World.OVERWORLD;
        }
        ResourceLocation rl = ResourceLocation.tryParse(locStr);
        if (rl == null) {
            return World.OVERWORLD;
        }
        return RegistryKey.create(Registry.DIMENSION_REGISTRY, rl);
    }
}
