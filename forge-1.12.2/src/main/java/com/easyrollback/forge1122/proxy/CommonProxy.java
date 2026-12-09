package com.easyrollback.forge1122.proxy;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1122.config.EasyRollbackConfig;
import com.easyrollback.forge1122.data.WorldIndexEventHandler;
import com.easyrollback.forge1122.rollback.ChunkFreezeGuard;
import com.easyrollback.forge1122.rollback.Forge1122HotRollbackEngine;
import com.easyrollback.forge1122.rollback.PendingRollbackScheduler;
import com.easyrollback.forge1122.scheduler.AutoBackupScheduler;
import java.util.List;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

/**
 * Common (dedicated-server safe) proxy.
 */
public class CommonProxy {

    public void preInit(FMLPreInitializationEvent event) {
        EasyRollbackConfig.init(event.getSuggestedConfigurationFile());
    }

    public void init(FMLInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(new WorldIndexEventHandler());
        MinecraftForge.EVENT_BUS.register(ChunkFreezeGuard.INSTANCE);
        Forge1122HotRollbackEngine.registerChunkLoadingCallback();
        MinecraftForge.EVENT_BUS.register(AutoBackupScheduler.INSTANCE);
        MinecraftForge.EVENT_BUS.register(PendingRollbackScheduler.INSTANCE);
    }

    public void handleBackupListOnClient(int dimensionId, List<BackupMetadata> backups) {
    }

    public void handleRollbackResultOnClient(RollbackResult result) {
    }

    public void handleAutoConfigOnClient(AutoBackupConfig config) {
    }

    public void handlePermissionListOnClient(boolean isOwner, List<PlayerPermissionEntry> entries) {
    }
}
