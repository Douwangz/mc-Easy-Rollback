package com.easyrollback.forge1710.data;

import com.easyrollback.forge1710.EasyRollbackMod;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import net.minecraft.world.WorldServer;
import net.minecraftforge.event.world.WorldEvent;

/**
 * Hooks {@link WorldEvent.Load} and {@link WorldEvent.Save} to bind per-dimension
 * {@link RollbackIndexData} into {@link com.easyrollback.forge1710.backend.Forge1710RollbackBackend}.
 */
public class WorldIndexEventHandler {

    @SubscribeEvent
    public void onWorldLoad(WorldEvent.Load event) {
        if (event.world == null || event.world.isRemote || !(event.world instanceof WorldServer)) {
            return;
        }
        WorldServer world = (WorldServer) event.world;
        if (world.provider == null || world.perWorldStorage == null || world.getSaveHandler() == null) {
            return;
        }
        RollbackIndexData data = RollbackIndexData.getOrCreate(world);
        EasyRollbackMod.getBackend().syncFromWorld(world, data);
    }

    @SubscribeEvent
    public void onWorldSave(WorldEvent.Save event) {
        if (event.world == null || event.world.isRemote || !(event.world instanceof WorldServer)) {
            return;
        }
        WorldServer world = (WorldServer) event.world;
        if (world.provider == null || world.perWorldStorage == null || world.getSaveHandler() == null) {
            return;
        }
        // Ensure RollbackIndexData is registered in perWorldStorage;
        // Forge's MapStorage.saveAllData() persists any dirty WorldSavedData during world save.
        RollbackIndexData data = RollbackIndexData.getOrCreate(world);
        EasyRollbackMod.getBackend().syncFromWorld(world, data);
    }
}
