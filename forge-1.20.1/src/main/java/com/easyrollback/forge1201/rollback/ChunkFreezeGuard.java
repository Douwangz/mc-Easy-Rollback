package com.easyrollback.forge1201.rollback;

import com.easyrollback.forge1201.backup.DimensionIdMapper;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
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
        if (event.getLevel() != null && !event.getLevel().isClientSide()
                && isDimensionFrozen(DimensionIdMapper.toInt(event.getLevel().dimension()))
                && event.isCancelable()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof Level) {
            Level w = (Level) event.getLevel();
            if (!w.isClientSide() && isDimensionFrozen(DimensionIdMapper.toInt(w.dimension()))) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof Level) {
            Level w = (Level) event.getLevel();
            if (!w.isClientSide() && isDimensionFrozen(DimensionIdMapper.toInt(w.dimension()))) {
                event.setCanceled(true);
            }
        }
    }
}
