package com.easyrollback.fabric1201;

import com.easyrollback.fabric1201.backend.Fabric1201RollbackBackend;
import com.easyrollback.fabric1201.config.EasyRollbackConfig;
import com.easyrollback.fabric1201.data.RollbackIndexData;
import com.easyrollback.fabric1201.network.NetworkHandler;
import com.easyrollback.fabric1201.rollback.ChunkFreezeGuard;
import com.easyrollback.fabric1201.rollback.PendingRollbackScheduler;
import com.easyrollback.fabric1201.scheduler.AutoBackupScheduler;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fabric 1.20.1 entrypoint for Easy Rollback.
 *
 * <p><strong>Compatibility Disclaimer:</strong> Assumes single-threaded main server tick
 * execution. Async chunk-loading / multithreaded chunk I/O mods (such as C2ME) may
 * conflict with region handle release and live chunk replacement.
 */
public class EasyRollbackFabricMod implements ModInitializer {

    public static final String MODID = "easyrollback";
    public static final Logger LOGGER = LoggerFactory.getLogger(MODID);

    private static final Fabric1201RollbackBackend BACKEND = new Fabric1201RollbackBackend();
    private static volatile MinecraftServer currentServer = null;

    @Override
    public void onInitialize() {
        EasyRollbackConfig.load();
        NetworkHandler.registerServerReceivers();
        ChunkFreezeGuard.register();

        ServerLifecycleEvents.SERVER_STARTED.register(server -> currentServer = server);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            if (currentServer == server) {
                currentServer = null;
            }
        });
        ServerWorldEvents.LOAD.register((server, level) -> {
            RollbackIndexData data = RollbackIndexData.getOrCreate(level);
            BACKEND.syncFromWorld(level, data);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            AutoBackupScheduler.INSTANCE.onServerTick(server);
            PendingRollbackScheduler.INSTANCE.onServerTick(server);
        });
    }

    public static MinecraftServer getServer() {
        return currentServer;
    }

    public static Fabric1201RollbackBackend getBackend() {
        return BACKEND;
    }
}
