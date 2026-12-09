package com.easyrollback.forge1201;

import com.easyrollback.forge1201.backend.Forge1201RollbackBackend;
import com.easyrollback.forge1201.client.ClientSetupHandler;
import com.easyrollback.forge1201.config.EasyRollbackConfig;
import com.easyrollback.forge1201.data.WorldIndexEventHandler;
import com.easyrollback.forge1201.network.NetworkHandler;
import com.easyrollback.forge1201.rollback.ChunkFreezeGuard;
import com.easyrollback.forge1201.rollback.PendingRollbackScheduler;
import com.easyrollback.forge1201.scheduler.AutoBackupScheduler;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Forge 1.20.1 entrypoint for Easy Rollback.
 *
 * <p><strong>Compatibility Disclaimer:</strong> Assumes single-threaded main server tick
 * execution. Multithreaded tick or async chunk-loading mods may conflict with region
 * handle release and live chunk replacement.
 */
@Mod(EasyRollbackMod.MODID)
public class EasyRollbackMod {

    public static final String MODID = "easyrollback";
    public static final Logger LOGGER = LogManager.getLogger(MODID);

    private static final Forge1201RollbackBackend BACKEND = new Forge1201RollbackBackend();

    public EasyRollbackMod() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, EasyRollbackConfig.SPEC);

        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener(this::onCommonSetup);
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientSetupHandler.register(modBus));

        MinecraftForge.EVENT_BUS.register(new WorldIndexEventHandler());
        MinecraftForge.EVENT_BUS.register(ChunkFreezeGuard.INSTANCE);
        MinecraftForge.EVENT_BUS.register(AutoBackupScheduler.INSTANCE);
        MinecraftForge.EVENT_BUS.register(PendingRollbackScheduler.INSTANCE);
    }

    public static Forge1201RollbackBackend getBackend() {
        return BACKEND;
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        NetworkHandler.registerPackets();
    }
}
