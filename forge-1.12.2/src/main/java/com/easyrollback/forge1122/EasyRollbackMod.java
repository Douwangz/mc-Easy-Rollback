package com.easyrollback.forge1122;

import com.easyrollback.forge1122.backend.Forge1122RollbackBackend;
import com.easyrollback.forge1122.network.NetworkHandler;
import com.easyrollback.forge1122.proxy.CommonProxy;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.Mod.EventHandler;
import net.minecraftforge.fml.common.Mod.Instance;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Forge 1.12.2 entrypoint for Easy Rollback.
 *
 * <p><strong>Compatibility Disclaimer:</strong> This mod relies on standard Forge
 * {@code WorldSavedData}, {@code getPerWorldStorage()}, and main-thread tick scheduling.
 * Multithreaded tick / async chunk-loading mods may conflict with region backup and
 * hot-rollback operations.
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
            clientSide = "com.easyrollback.forge1122.proxy.ClientProxy",
            serverSide = "com.easyrollback.forge1122.proxy.CommonProxy"
    )
    public static CommonProxy proxy;

    private static final Forge1122RollbackBackend BACKEND = new Forge1122RollbackBackend();

    public static Forge1122RollbackBackend getBackend() {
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
