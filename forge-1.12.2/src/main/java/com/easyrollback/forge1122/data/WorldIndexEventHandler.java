package com.easyrollback.forge1122.data;

import com.easyrollback.forge1122.EasyRollbackMod;
import net.minecraft.world.WorldServer;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Hooks {@link WorldEvent.Load} and {@link WorldEvent.Save} to bind {@link RollbackIndexData}
 * into {@link com.easyrollback.forge1122.backend.Forge1122RollbackBackend}.
 */
public class WorldIndexEventHandler {

    @SubscribeEvent
    public void onWorldLoad(WorldEvent.Load event) {
        if (event.getWorld() == null || event.getWorld().isRemote || !(event.getWorld() instanceof WorldServer)) {
            return;
        }
        WorldServer world = (WorldServer) event.getWorld();
        if (world.provider == null || world.getPerWorldStorage() == null || world.getSaveHandler() == null) {
            return;
        }
        RollbackIndexData data = RollbackIndexData.getOrCreate(world);
        EasyRollbackMod.getBackend().syncFromWorld(world, data);
    }

    @SubscribeEvent
    public void onWorldSave(WorldEvent.Save event) {
        if (event.getWorld() == null || event.getWorld().isRemote || !(event.getWorld() instanceof WorldServer)) {
            return;
        }
        WorldServer world = (WorldServer) event.getWorld();
        if (world.provider == null || world.getPerWorldStorage() == null || world.getSaveHandler() == null) {
            return;
        }
        RollbackIndexData data = RollbackIndexData.getOrCreate(world);
        EasyRollbackMod.getBackend().syncFromWorld(world, data);
    }
}
