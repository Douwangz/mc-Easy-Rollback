package com.easyrollback.forge1122.rollback;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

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
        if (event.getEntityPlayer() != null
                && event.getWorld() != null
                && !event.getWorld().isRemote
                && isDimensionFrozen(event.getWorld().provider.getDimension())
                && event.isCancelable()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.getWorld() != null
                && !event.getWorld().isRemote
                && isDimensionFrozen(event.getWorld().provider.getDimension())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onBlockPlace(BlockEvent.PlaceEvent event) {
        if (event.getWorld() != null
                && !event.getWorld().isRemote
                && isDimensionFrozen(event.getWorld().provider.getDimension())) {
            event.setCanceled(true);
        }
    }
}
