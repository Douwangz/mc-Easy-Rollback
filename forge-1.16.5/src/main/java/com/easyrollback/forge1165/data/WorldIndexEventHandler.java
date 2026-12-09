package com.easyrollback.forge1165.data;

import com.easyrollback.forge1165.EasyRollbackMod;
import net.minecraft.world.server.ServerWorld;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Hooks {@link WorldEvent.Load} and {@link WorldEvent.Save} to sync {@link RollbackIndexData}.
 */
public class WorldIndexEventHandler {

    @SubscribeEvent
    public void onWorldLoad(WorldEvent.Load event) {
        if (event.getWorld() == null || event.getWorld().isClientSide() || !(event.getWorld() instanceof ServerWorld)) {
            return;
        }
        ServerWorld world = (ServerWorld) event.getWorld();
        RollbackIndexData data = RollbackIndexData.getOrCreate(world);
        EasyRollbackMod.getBackend().syncFromWorld(world, data);
    }

    @SubscribeEvent
    public void onWorldSave(WorldEvent.Save event) {
        if (event.getWorld() == null || event.getWorld().isClientSide() || !(event.getWorld() instanceof ServerWorld)) {
            return;
        }
        ServerWorld world = (ServerWorld) event.getWorld();
        RollbackIndexData data = RollbackIndexData.getOrCreate(world);
        EasyRollbackMod.getBackend().syncFromWorld(world, data);
    }
}
