package com.easyrollback.forge1201.data;

import com.easyrollback.forge1201.EasyRollbackMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public class WorldIndexEventHandler {

    @SubscribeEvent
    public void onWorldLoad(LevelEvent.Load event) {
        if (event.getLevel() == null || event.getLevel().isClientSide() || !(event.getLevel() instanceof ServerLevel)) {
            return;
        }
        ServerLevel level = (ServerLevel) event.getLevel();
        RollbackIndexData data = RollbackIndexData.getOrCreate(level);
        EasyRollbackMod.getBackend().syncFromWorld(level, data);
    }

    @SubscribeEvent
    public void onWorldSave(LevelEvent.Save event) {
        if (event.getLevel() == null || event.getLevel().isClientSide() || !(event.getLevel() instanceof ServerLevel)) {
            return;
        }
        ServerLevel level = (ServerLevel) event.getLevel();
        RollbackIndexData data = RollbackIndexData.getOrCreate(level);
        EasyRollbackMod.getBackend().syncFromWorld(level, data);
    }
}
