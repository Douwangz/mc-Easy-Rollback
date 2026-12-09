package com.easyrollback.forge1165.rollback;

import com.easyrollback.forge1165.backup.DimensionIdMapper;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.World;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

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
        if (event.getWorld() != null && !event.getWorld().isClientSide()
                && isDimensionFrozen(DimensionIdMapper.toInt(event.getWorld().dimension()))
                && event.isCancelable()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.getWorld() instanceof World) {
            World w = (World) event.getWorld();
            if (!w.isClientSide() && isDimensionFrozen(DimensionIdMapper.toInt(w.dimension()))) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getWorld() instanceof World) {
            World w = (World) event.getWorld();
            if (!w.isClientSide() && isDimensionFrozen(DimensionIdMapper.toInt(w.dimension()))) {
                event.setCanceled(true);
            }
        }
    }
}
