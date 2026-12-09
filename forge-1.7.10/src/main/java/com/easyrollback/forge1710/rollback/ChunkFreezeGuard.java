package com.easyrollback.forge1710.rollback;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.BlockEvent;

/**
 * Briefly freezes player block interactions inside a dimension while a hot rollback
 * is replacing MCA files and re-applying chunk data.
 */
public final class ChunkFreezeGuard {

    public static final ChunkFreezeGuard INSTANCE = new ChunkFreezeGuard();

    private final Set<Integer> frozenDimensions =
            Collections.newSetFromMap(new ConcurrentHashMap<Integer, Boolean>());

    private ChunkFreezeGuard() {
    }

    public void freezeDimension(int dimensionId) {
        frozenDimensions.add(Integer.valueOf(dimensionId));
    }

    public void unfreezeDimension(int dimensionId) {
        frozenDimensions.remove(Integer.valueOf(dimensionId));
    }

    public boolean isDimensionFrozen(int dimensionId) {
        return frozenDimensions.contains(Integer.valueOf(dimensionId));
    }

    @SubscribeEvent
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.entityPlayer != null
                && event.entityPlayer.worldObj != null
                && !event.entityPlayer.worldObj.isRemote
                && isDimensionFrozen(event.entityPlayer.worldObj.provider.dimensionId)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.world != null
                && !event.world.isRemote
                && isDimensionFrozen(event.world.provider.dimensionId)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onBlockPlace(BlockEvent.PlaceEvent event) {
        if (event.world != null
                && !event.world.isRemote
                && isDimensionFrozen(event.world.provider.dimensionId)) {
            event.setCanceled(true);
        }
    }
}
