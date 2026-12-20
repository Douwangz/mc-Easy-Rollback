package com.easyrollback.forge1710;

import com.easyrollback.forge1710.backend.Forge1710RollbackBackend;
import com.easyrollback.forge1710.network.NetworkHandler;
import com.easyrollback.forge1710.proxy.CommonProxy;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.Mod.EventHandler;
import cpw.mods.fml.common.Mod.Instance;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Forge 1.7.10 entrypoint for Easy Rollback.
 *
 * <p><strong>Compatibility Disclaimer:</strong> This mod relies on standard Forge
 * {@code WorldSavedData}, {@code perWorldStorage}, and main-thread tick scheduling.
 * Multithreaded tick / async chunk-loading mods (e.g., TickThreading or custom async
 * region I/O patches) may conflict with region backup and hot-rollback operations.
 */
@Mod(
        modid = EasyRollbackMod.MODID,
        name = EasyRollbackMod.NAME,
        version = EasyRollbackMod.VERSION,
        acceptableRemoteVersions = "0.1.3"
)
public class EasyRollbackMod {

    public static final String MODID = "easyrollback";
    public static final String NAME = "Easy Rollback";
    public static final String VERSION = "0.1.3";

    public static final Logger LOGGER = LogManager.getLogger(MODID);

    @Instance(MODID)
    public static EasyRollbackMod instance;

    @SidedProxy(
            clientSide = "com.easyrollback.forge1710.proxy.ClientProxy",
            serverSide = "com.easyrollback.forge1710.proxy.CommonProxy"
    )
    public static CommonProxy proxy;

    private static final Forge1710RollbackBackend BACKEND = new Forge1710RollbackBackend();

    public static Forge1710RollbackBackend getBackend() {
        return BACKEND;
    }

    @EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        NetworkHandler.registerPackets();
        proxy.preInit(event);
    }

    @EventHandler
    public void init(FMLInitializationEvent event) {
        proxy.init(event);
    }
}
