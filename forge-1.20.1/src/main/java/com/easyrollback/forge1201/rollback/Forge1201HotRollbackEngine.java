package com.easyrollback.forge1201.rollback;

import com.easyrollback.core.backup.BackupArchiveLayout;
import com.easyrollback.core.backup.McaBackupEngine;
import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.core.rollback.RollbackAreaCalculator;
import com.easyrollback.forge1201.EasyRollbackMod;
import com.easyrollback.forge1201.backup.DimensionIdMapper;
import com.easyrollback.forge1201.backup.Forge1201WorldStorageHelper;
import com.easyrollback.forge1201.config.EasyRollbackConfig;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Forge 1.20.1 hot-rollback engine.
 *
 * <p><strong>Compatibility Disclaimer:</strong> Assumes single-threaded main server tick
 * execution. Multithreaded tick or async chunk-loading mods may conflict with region
 * handle release and live chunk replacement.
 */
public final class Forge1201HotRollbackEngine {

    private static final Codec<PalettedContainer<BlockState>> BLOCK_STATE_CODEC = PalettedContainer.codecRW(
            Block.BLOCK_STATE_REGISTRY,
            BlockState.CODEC,
            PalettedContainer.Strategy.SECTION_STATES,
            Blocks.AIR.defaultBlockState());

    private final McaBackupEngine backupEngine;

    public Forge1201HotRollbackEngine(McaBackupEngine backupEngine) {
        this.backupEngine = backupEngine;
    }

    public RollbackResult rollbackDimension(
            ServerLevel level,
            File archiveRoot,
            File extraDimDir,
            int archiveDimId,
            String backupId) {
        if (level == null || level.getChunkSource() == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.dim_not_loaded"));
        }
        int dimId = DimensionIdMapper.toInt(level.dimension());
        if (EasyRollbackConfig.isDimensionBlacklisted(dimId)) {
            return RollbackResult.fail(LangText.of("easyrollback.err.dim_blacklisted", Integer.valueOf(dimId)));
        }
        BackupArchiveLayout layout = backupEngine.getArchiveLayout();

        List<ChunkPos> forcedByUs = new ArrayList<ChunkPos>();
        List<LevelChunk> modifiedChunks = new ArrayList<LevelChunk>();

        ChunkFreezeGuard.INSTANCE.freezeDimension(dimId);
        try {
            List<ChunkPos> targetCoords = collectLoadedCoords(level);
            for (ChunkPos pos : targetCoords) {
                if (level.setChunkForced(pos.x, pos.z, true)) {
                    forcedByUs.add(pos);
                }
            }

            Forge1201WorldStorageHelper.flushWorldToDisk(level);
            Forge1201WorldStorageHelper.releaseRegionFileLocks(level);

            File targetRegionDir = Forge1201WorldStorageHelper.getDimensionRegionDir(level);
            backupEngine.restoreMcaFiles(archiveRoot, archiveDimId, backupId, targetRegionDir, null);

            File archivedEntitiesDir = extraDimDir != null ? new File(extraDimDir, "entities") : null;
            File archivedPoiDir = extraDimDir != null ? new File(extraDimDir, "poi") : null;
            Forge1201WorldStorageHelper.copyMcaFolder(archivedEntitiesDir, Forge1201WorldStorageHelper.getDimensionEntitiesDir(level));
            Forge1201WorldStorageHelper.copyMcaFolder(archivedPoiDir, Forge1201WorldStorageHelper.getDimensionPoiDir(level));

            Map<File, RegionFile> openSnapshots = new HashMap<File, RegionFile>();
            try {
                for (ChunkPos coord : targetCoords) {
                    LevelChunk liveChunk = level.getChunkSource().getChunkNow(coord.x, coord.z);
                    if (liveChunk == null) {
                        continue;
                    }
                    String mcaName = RollbackAreaCalculator.getMcaFileName(coord.x, coord.z);
                    File archivedMca = layout.resolveArchivedMcaFile(archiveRoot, archiveDimId, backupId, mcaName);
                    if (!archivedMca.isFile()) {
                        continue;
                    }
                    RegionFile rf = getOrOpenRegion(openSnapshots, archivedMca);
                    CompoundTag chunkTag = readChunkNbt(rf, coord);
                    if (chunkTag != null) {
                        CompoundTag entityTag = null;
                        if (archivedEntitiesDir != null) {
                            File entMca = new File(archivedEntitiesDir, mcaName);
                            if (entMca.isFile()) {
                                entityTag = readChunkNbt(getOrOpenRegion(openSnapshots, entMca), coord);
                            }
                        }
                        applyChunkNbtToLive(level, liveChunk, chunkTag, entityTag, true);
                        modifiedChunks.add(liveChunk);
                    }
                }
            } finally {
                closeAll(openSnapshots.values());
            }

            syncModifiedChunksToPlayers(level, modifiedChunks);
            return RollbackResult.ok(
                    LangText.of("easyrollback.ok.rollback_done",
                            Integer.valueOf(modifiedChunks.size()), Integer.valueOf(0)),
                    modifiedChunks.size());
        } catch (Exception e) {
            EasyRollbackMod.LOGGER.error("Hot rollback failed in dim " + dimId, e);
            return RollbackResult.fail(LangText.of("easyrollback.err.rollback_failed", e.getMessage()));
        } finally {
            for (ChunkPos pos : forcedByUs) {
                level.setChunkForced(pos.x, pos.z, false);
            }
            ChunkFreezeGuard.INSTANCE.unfreezeDimension(dimId);
        }
    }

    public RollbackResult rollbackPartialChunks(
            ServerLevel level,
            File partialSnapshotDir,
            int minChunkX,
            int maxChunkX,
            int minChunkZ,
            int maxChunkZ) {
        if (level == null || level.getChunkSource() == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.dim_not_loaded"));
        }
        int dimId = DimensionIdMapper.toInt(level.dimension());
        if (EasyRollbackConfig.isDimensionBlacklisted(dimId)) {
            return RollbackResult.fail(LangText.of("easyrollback.err.dim_blacklisted", Integer.valueOf(dimId)));
        }

        int x0 = Math.min(minChunkX, maxChunkX);
        int x1 = Math.max(minChunkX, maxChunkX);
        int z0 = Math.min(minChunkZ, maxChunkZ);
        int z1 = Math.max(minChunkZ, maxChunkZ);

        List<ChunkPos> targetCoords = new ArrayList<ChunkPos>();
        for (int cx = x0; cx <= x1; cx++) {
            for (int cz = z0; cz <= z1; cz++) {
                targetCoords.add(new ChunkPos(cx, cz));
            }
        }

        List<ChunkPos> forcedByUs = new ArrayList<ChunkPos>();
        List<LevelChunk> modifiedChunks = new ArrayList<LevelChunk>();

        ChunkFreezeGuard.INSTANCE.freezeDimension(dimId);
        try {
            for (ChunkPos pos : targetCoords) {
                if (level.setChunkForced(pos.x, pos.z, true)) {
                    forcedByUs.add(pos);
                }
            }

            File snapshotRegionDir = new File(partialSnapshotDir, "region");
            File snapshotEntitiesDir = new File(partialSnapshotDir, "entities");
            Map<File, RegionFile> openSnapshots = new HashMap<File, RegionFile>();
            try {
                for (ChunkPos coord : targetCoords) {
                    LevelChunk liveChunk = level.getChunk(coord.x, coord.z);
                    String mcaName = RollbackAreaCalculator.getMcaFileName(coord.x, coord.z);
                    File archivedMca = new File(snapshotRegionDir, mcaName);
                    if (!archivedMca.isFile()) {
                        continue;
                    }
                    RegionFile rf = getOrOpenRegion(openSnapshots, archivedMca);
                    CompoundTag chunkTag = readChunkNbt(rf, coord);
                    if (chunkTag != null && liveChunk != null) {
                        CompoundTag entityTag = null;
                        File entMca = new File(snapshotEntitiesDir, mcaName);
                        if (entMca.isFile()) {
                            entityTag = readChunkNbt(getOrOpenRegion(openSnapshots, entMca), coord);
                        }
                        applyChunkNbtToLive(level, liveChunk, chunkTag, entityTag, entityTag != null);
                        modifiedChunks.add(liveChunk);
                    }
                }
            } finally {
                closeAll(openSnapshots.values());
            }

            Forge1201WorldStorageHelper.flushWorldToDisk(level);
            Forge1201WorldStorageHelper.releaseRegionFileLocks(level);
            syncModifiedChunksToPlayers(level, modifiedChunks);

            return RollbackResult.ok(
                    LangText.of("easyrollback.ok.partial_rollback_done",
                            Integer.valueOf(dimId), Integer.valueOf(modifiedChunks.size())),
                    modifiedChunks.size());
        } catch (Exception e) {
            EasyRollbackMod.LOGGER.error("Partial-chunk hot rollback failed in dim " + dimId, e);
            return RollbackResult.fail(LangText.of("easyrollback.err.rollback_failed", e.getMessage()));
        } finally {
            for (ChunkPos pos : forcedByUs) {
                level.setChunkForced(pos.x, pos.z, false);
            }
            ChunkFreezeGuard.INSTANCE.unfreezeDimension(dimId);
        }
    }

    private static RegionFile getOrOpenRegion(Map<File, RegionFile> cache, File file) throws IOException {
        RegionFile rf = cache.get(file);
        if (rf == null) {
            rf = new RegionFile(file.toPath(), file.getParentFile().toPath(), true);
            cache.put(file, rf);
        }
        return rf;
    }

    private static CompoundTag readChunkNbt(RegionFile rf, ChunkPos pos) throws IOException {
        DataInputStream dis = rf.getChunkDataInputStream(pos);
        if (dis == null) {
            return null;
        }
        try {
            return NbtIo.read(dis);
        } finally {
            dis.close();
        }
    }

    private static void closeAll(Iterable<RegionFile> files) {
        for (RegionFile rf : files) {
            try {
                rf.close();
            } catch (Exception ignored) {
            }
        }
    }

    @SuppressWarnings({"rawtypes"})
    private static List<ChunkPos> collectLoadedCoords(ServerLevel level) {
        List<ChunkPos> coords = new ArrayList<ChunkPos>();
        ChunkMap chunkMap = level.getChunkSource().chunkMap;
        try {
            for (Field f : ChunkMap.class.getDeclaredFields()) {
                if (Long2ObjectLinkedOpenHashMap.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Long2ObjectLinkedOpenHashMap map = (Long2ObjectLinkedOpenHashMap) f.get(chunkMap);
                    if (map != null) {
                        for (Object val : map.values()) {
                            if (val instanceof ChunkHolder) {
                                LevelChunk c = ((ChunkHolder) val).getTickingChunk();
                                if (c != null) {
                                    coords.add(c.getPos());
                                }
                            }
                        }
                        if (!coords.isEmpty()) {
                            return coords;
                        }
                    }
                }
            }
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("Fallback loaded-chunk scan via players", t);
        }
        Set<ChunkPos> unique = new HashSet<ChunkPos>();
        for (ServerPlayer p : level.players()) {
            int cx = Mth.floor(p.getX()) >> 4;
            int cz = Mth.floor(p.getZ()) >> 4;
            for (int dx = -8; dx <= 8; dx++) {
                for (int dz = -8; dz <= 8; dz++) {
                    if (level.getChunkSource().getChunkNow(cx + dx, cz + dz) != null) {
                        unique.add(new ChunkPos(cx + dx, cz + dz));
                    }
                }
            }
        }
        coords.addAll(unique);
        return coords;
    }

    private static void applyChunkNbtToLive(
            ServerLevel level,
            LevelChunk liveChunk,
            CompoundTag chunkRoot,
            CompoundTag entityChunkTag,
            boolean restoreEntities) {
        // 1. Remove old BlockEntities
        List<BlockPos> oldTePositions = new ArrayList<BlockPos>(liveChunk.getBlockEntities().keySet());
        for (BlockPos pos : oldTePositions) {
            liveChunk.removeBlockEntity(pos);
        }

        // 2. Apply block sections (1.20.1 stores sections directly in root with negative Y support)
        LevelChunkSection[] sections = liveChunk.getSections();
        int minSectionY = level.getMinSection();
        ListTag sectionList = chunkRoot.getList("sections", Tag.TAG_COMPOUND);
        for (int i = 0; i < sectionList.size(); i++) {
            CompoundTag secTag = sectionList.getCompound(i);
            int secY = secTag.getByte("Y");
            int idx = secY - minSectionY;
            if (idx >= 0 && idx < sections.length && secTag.contains("block_states", Tag.TAG_COMPOUND)) {
                LevelChunkSection existing = sections[idx];
                PalettedContainer<BlockState> decoded = BLOCK_STATE_CODEC
                        .parse(NbtOps.INSTANCE, secTag.getCompound("block_states"))
                        .resultOrPartial(err -> EasyRollbackMod.LOGGER.warn("BlockState section decode warn: {}", err))
                        .orElse(null);
                if (decoded != null) {
                    LevelChunkSection replacement = new LevelChunkSection(decoded, existing.getBiomes());
                    replacement.recalcBlockCounts();
                    sections[idx] = replacement;
                }
            }
        }

        // 3. Restore BlockEntities (preserving 100% of third-party mod NBT)
        ListTag beList = chunkRoot.getList("block_entities", Tag.TAG_COMPOUND);
        for (int i = 0; i < beList.size(); i++) {
            CompoundTag beTag = beList.getCompound(i);
            try {
                BlockPos pos = new BlockPos(beTag.getInt("x"), beTag.getInt("y"), beTag.getInt("z"));
                BlockEntity be = BlockEntity.loadStatic(pos, liveChunk.getBlockState(pos), beTag);
                if (be != null) {
                    liveChunk.setBlockEntity(be);
                }
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.warn("Failed to restore 1.20.1 BlockEntity", t);
            }
        }

        // 4. Restore non-player Entities from entities/*.mca if available
        if (restoreEntities) {
            ChunkPos cPos = liveChunk.getPos();
            AABB box = new AABB(
                    cPos.getMinBlockX(), level.getMinBuildHeight(), cPos.getMinBlockZ(),
                    cPos.getMaxBlockX() + 1.0, level.getMaxBuildHeight(), cPos.getMaxBlockZ() + 1.0);
            for (Entity oldEnt : level.getEntities((Entity) null, box, e -> !(e instanceof Player))) {
                oldEnt.discard();
            }
            if (entityChunkTag != null && entityChunkTag.contains("Entities", Tag.TAG_LIST)) {
                ListTag entList = entityChunkTag.getList("Entities", Tag.TAG_COMPOUND);
                EntityType.loadEntitiesRecursive(entList, level).forEach(ent -> {
                    if (!(ent instanceof Player)) {
                        level.addFreshEntity(ent);
                    }
                });
            }
        }

        Heightmap.primeHeightmaps(liveChunk, EnumSet.of(
                Heightmap.Types.MOTION_BLOCKING,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Heightmap.Types.OCEAN_FLOOR,
                Heightmap.Types.WORLD_SURFACE));
        liveChunk.setUnsaved(true);
    }

    private static void syncModifiedChunksToPlayers(ServerLevel level, List<LevelChunk> modifiedChunks) {
        if (modifiedChunks.isEmpty()) {
            return;
        }
        Set<ChunkPos> modifiedSet = new HashSet<ChunkPos>(modifiedChunks.size());
        for (LevelChunk c : modifiedChunks) {
            modifiedSet.add(c.getPos());
            level.getChunkSource().chunkMap.getPlayers(c.getPos(), false).forEach(player -> {
                player.connection.send(new ClientboundLevelChunkWithLightPacket(c, level.getLightEngine(), null, null));
                for (BlockEntity be : c.getBlockEntities().values()) {
                    try {
                        Packet<?> pkt = be.getUpdatePacket();
                        if (pkt != null) {
                            player.connection.send(pkt);
                        }
                    } catch (Throwable t) {
                        EasyRollbackMod.LOGGER.warn("Failed to send BlockEntity update packet", t);
                    }
                }
            });
        }

        for (ServerPlayer player : level.players()) {
            ChunkPos pPos = new ChunkPos(player.blockPosition());
            if (modifiedSet.contains(pPos)) {
                int bx = Mth.floor(player.getX());
                int by = Mth.floor(player.getY());
                int bz = Mth.floor(player.getZ());
                boolean insideSolid = level.getBlockState(new BlockPos(bx, by, bz)).blocksMotion()
                        || level.getBlockState(new BlockPos(bx, by + 1, bz)).blocksMotion();
                boolean overVoid = by < level.getMinBuildHeight()
                        || !level.getBlockState(new BlockPos(bx, by - 1, bz)).blocksMotion();
                if (insideSolid || overVoid) {
                    int safeY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz) + 1;
                    player.connection.teleport(
                            player.getX(), Math.max(level.getMinBuildHeight() + 1.0, safeY),
                            player.getZ(), player.getYRot(), player.getXRot());
                }
            }
        }
    }
}
