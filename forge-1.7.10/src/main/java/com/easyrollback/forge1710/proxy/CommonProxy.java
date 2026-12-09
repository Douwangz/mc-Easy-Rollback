package com.easyrollback.forge1710.proxy;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1710.config.EasyRollbackConfig;
import com.easyrollback.forge1710.data.WorldIndexEventHandler;
import com.easyrollback.forge1710.network.MainThreadScheduler;
import com.easyrollback.forge1710.rollback.ChunkFreezeGuard;
import com.easyrollback.forge1710.rollback.Forge1710HotRollbackEngine;
import com.easyrollback.forge1710.rollback.PendingRollbackScheduler;
import com.easyrollback.forge1710.scheduler.AutoBackupScheduler;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import java.util.List;
import net.minecraftforge.common.MinecraftForge;

/**
 * Common (dedicated-server safe) proxy.
 *
 * <p>Important 1.7.10 constraint: Never reference {@code net.minecraft.client.*}
 * classes here; dedicated servers will throw {@link NoClassDefFoundError}.
 */
public class CommonProxy {

    public void preInit(FMLPreInitializationEvent event) {
        EasyRollbackConfig.init(event.getSuggestedConfigurationFile());
    }

    public void init(FMLInitializationEvent event) {
        // WorldEvent.Load / WorldEvent.Save / BlockEvent / PlayerInteractEvent fire on MinecraftForge.EVENT_BUS in 1.7.10.
        MinecraftForge.EVENT_BUS.register(new WorldIndexEventHandler());
        MinecraftForge.EVENT_BUS.register(ChunkFreezeGuard.INSTANCE);
        Forge1710HotRollbackEngine.registerChunkLoadingCallback();
        // TickEvent.ServerTickEvent fires on FMLCommonHandler.instance().bus() in 1.7.10.
        FMLCommonHandler.instance().bus().register(new MainThreadScheduler.ServerTickHandler());
        FMLCommonHandler.instance().bus().register(AutoBackupScheduler.INSTANCE);
        FMLCommonHandler.instance().bus().register(PendingRollbackScheduler.INSTANCE);
    }

    /**
     * Client-only hook overridden by {@link ClientProxy}.
     */
    public void handleBackupListOnClient(int dimensionId, List<BackupMetadata> backups) {
        // No-op on dedicated server.
    }

    /**
     * Client-only hook overridden by {@link ClientProxy}.
     */
    public void handleRollbackResultOnClient(RollbackResult result) {
        // No-op on dedicated server.
    }

    /**
     * Client-only hook overridden by {@link ClientProxy}.
     */
    public void handleAutoConfigOnClient(AutoBackupConfig config) {
        // No-op on dedicated server.
    }

    /**
     * Client-only hook overridden by {@link ClientProxy}.
     */
    public void handlePermissionListOnClient(boolean isOwner, List<PlayerPermissionEntry> entries) {
        // No-op on dedicated server.
    }
}
