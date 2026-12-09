package com.easyrollback.fabric1201.rollback;

import com.easyrollback.fabric1201.backup.DimensionIdMapper;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.world.InteractionResult;

public final class ChunkFreezeGuard {

    public static final ChunkFreezeGuard INSTANCE = new ChunkFreezeGuard();

    private final Set<Integer> frozenDimensions =
            Collections.newSetFromMap(new ConcurrentHashMap<Integer, Boolean>());

    private ChunkFreezeGuard() {
    }

    public static void register() {
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (!world.isClientSide() && INSTANCE.isDimensionFrozen(DimensionIdMapper.toInt(world.dimension()))) {
                return false;
            }
            return true;
        });
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (!world.isClientSide() && INSTANCE.isDimensionFrozen(DimensionIdMapper.toInt(world.dimension()))) {
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });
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
}
