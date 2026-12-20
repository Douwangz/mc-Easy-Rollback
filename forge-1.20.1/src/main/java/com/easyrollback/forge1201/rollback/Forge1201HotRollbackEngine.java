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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceLocation;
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
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.ticks.TickPriority;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.ChunkEvent;

/**
 * Forge 1.20.1 hot-rollback engine (Three-Phase Atomic Grid-Safe Edition).
 *
 * <p>Key compatibility guarantees:
 * <ul>
 *   <li>Scans ALL {@link ChunkHolder} maps ({@code updatingChunkMap}, {@code visibleChunkMap},
 *       {@code pendingUnloads}) including non-ticking {@code FULL} border chunks between
 *       simulation distance and render distance.</li>
 *   <li>Uses {@link LevelChunk#addAndRegisterBlockEntity} (instead of {@code setBlockEntity})
 *       so {@code BlockEntityTicker}s, {@code GameEventListener}s, and {@code BlockEntity.onLoad()}
 *       are properly restored for AE2, Mekanism, Create, Thermal, Powah, Flux Networks, etc.</li>
 *   <li>Executes a three-phase commit (Unload All -&gt; Write All Blocks -&gt; Register All BEs +
 *       {@link ChunkEvent.Load}) followed by T+0 / T+2 / T+10 neighbor handshakes and client sync.</li>
 * </ul>
 */
public final class Forge1201HotRollbackEngine {

    private static final Codec<PalettedContainer<BlockState>> BLOCK_STATE_CODEC = PalettedContainer.codecRW(
            Block.BLOCK_STATE_REGISTRY,
            BlockState.CODEC,
            PalettedContainer.Strategy.SECTION_STATES,
            Blocks.AIR.defaultBlockState());

    private static final class ChunkSnapshotEntry {
        final LevelChunk liveChunk;
        final CompoundTag chunkRoot;
        final CompoundTag entityChunkTag;
        final boolean restoreEntities;

        ChunkSnapshotEntry(
                LevelChunk liveChunk,
                CompoundTag chunkRoot,
                CompoundTag entityChunkTag,
                boolean restoreEntities) {
            this.liveChunk = liveChunk;
            this.chunkRoot = chunkRoot;
            this.entityChunkTag = entityChunkTag;
            this.restoreEntities = restoreEntities;
        }
    }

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
        return rollbackDimension(level, archiveRoot, extraDimDir, archiveDimId, backupId, null);
    }

    public RollbackResult rollbackDimension(
            ServerLevel level,
            File archiveRoot,
            File extraDimDir,
            int archiveDimId,
            String backupId,
            List<int[]> forcedChunkHints) {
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

            List<ChunkSnapshotEntry> batch = new ArrayList<ChunkSnapshotEntry>(targetCoords.size());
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
                    File readableMca = archivedMca.getName().endsWith(BackupArchiveLayout.GZIP_SUFFIX)
                            ? new File(targetRegionDir, mcaName)
                            : archivedMca;
                    if (!readableMca.isFile()) {
                        continue;
                    }
                    RegionFile rf = getOrOpenRegion(openSnapshots, readableMca);
                    CompoundTag chunkTag = readChunkNbt(rf, coord);
                    if (chunkTag != null) {
                        CompoundTag entityTag = null;
                        if (archivedEntitiesDir != null) {
                            File entMca = new File(archivedEntitiesDir, mcaName);
                            if (entMca.isFile()) {
                                entityTag = readChunkNbt(getOrOpenRegion(openSnapshots, entMca), coord);
                            }
                        }
                        batch.add(new ChunkSnapshotEntry(liveChunk, chunkTag, entityTag, true));
                    }
                }
            } finally {
                closeAll(openSnapshots.values());
            }

            List<BlockPos> restoredBePositions = applyBatchThreePhase(level, batch, modifiedChunks, false);

            if (forcedChunkHints != null && !forcedChunkHints.isEmpty()) {
                for (int[] fc : forcedChunkHints) {
                    if (fc != null && fc.length >= 2
                            && level.getChunkSource().getChunkNow(fc[0], fc[1]) == null) {
                        try {
                            LevelChunk woken = level.getChunk(fc[0], fc[1]);
                            if (woken != null) {
                                restoredBePositions.addAll(woken.getBlockEntities().keySet());
                            }
                        } catch (Throwable t) {
                            EasyRollbackMod.LOGGER.warn("Failed to wake forced chunk " + fc[0] + "," + fc[1], t);
                        }
                    }
                }
            }

            syncModifiedChunksToPlayers(level, modifiedChunks);
            schedulePostRollbackGridRefresh(level, restoredBePositions);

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
            List<ChunkSnapshotEntry> batch = new ArrayList<ChunkSnapshotEntry>(targetCoords.size());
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
                        batch.add(new ChunkSnapshotEntry(liveChunk, chunkTag, entityTag, entityTag != null));
                    }
                }
            } finally {
                closeAll(openSnapshots.values());
            }

            List<BlockPos> restoredBePositions = applyBatchThreePhase(level, batch, modifiedChunks, true);

            Forge1201WorldStorageHelper.flushWorldToDisk(level);
            Forge1201WorldStorageHelper.releaseRegionFileLocks(level);
            syncModifiedChunksToPlayers(level, modifiedChunks);
            schedulePostRollbackGridRefresh(level, restoredBePositions);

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

    private static List<BlockPos> applyBatchThreePhase(
            ServerLevel level,
            List<ChunkSnapshotEntry> batch,
            List<LevelChunk> outModifiedChunks,
            boolean notifyChunkBorders) {
        List<BlockPos> notifyPositions = new ArrayList<BlockPos>();
        if (batch.isEmpty()) {
            return notifyPositions;
        }

        // ==================== PHASE 1: GLOBAL CLEAN UNLOAD ====================
        for (ChunkSnapshotEntry entry : batch) {
            LevelChunk liveChunk = entry.liveChunk;
            try {
                MinecraftForge.EVENT_BUS.post(new ChunkEvent.Unload(liveChunk));
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.warn("Mod ChunkEvent.Unload listener threw during hot rollback", t);
            }

            List<Map.Entry<BlockPos, BlockEntity>> oldBes =
                    new ArrayList<Map.Entry<BlockPos, BlockEntity>>(liveChunk.getBlockEntities().entrySet());
            for (Map.Entry<BlockPos, BlockEntity> beEntry : oldBes) {
                BlockPos pos = beEntry.getKey();
                BlockEntity oldBe = beEntry.getValue();
                if (oldBe != null) {
                    try {
                        oldBe.onChunkUnloaded();
                    } catch (Throwable t) {
                        EasyRollbackMod.LOGGER.warn("Failed onChunkUnloaded on old BlockEntity", t);
                    }
                }
                // removeBlockEntity calls setRemoved() -> invalidateCaps() and removes BlockEntityTicker
                liveChunk.removeBlockEntity(pos);
            }

            if (entry.restoreEntities) {
                ChunkPos cPos = liveChunk.getPos();
                AABB box = new AABB(
                        cPos.getMinBlockX(), level.getMinBuildHeight(), cPos.getMinBlockZ(),
                        cPos.getMaxBlockX() + 1.0, level.getMaxBuildHeight(), cPos.getMaxBlockZ() + 1.0);
                for (Entity oldEnt : level.getEntities((Entity) null, box, e -> !(e instanceof Player))) {
                    if (oldEnt.isVehicle()) {
                        oldEnt.ejectPassengers();
                    }
                    if (oldEnt.isPassenger()) {
                        oldEnt.stopRiding();
                    }
                    oldEnt.discard();
                }
            }
        }

        // ==================== PHASE 2: GLOBAL BLOCK SECTIONS & HEIGHTMAPS ====================
        int minSectionY = level.getMinSection();
        for (ChunkSnapshotEntry entry : batch) {
            LevelChunk liveChunk = entry.liveChunk;
            CompoundTag chunkRoot = entry.chunkRoot;

            LevelChunkSection[] sections = liveChunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                PalettedContainer<BlockState> emptyStates = new PalettedContainer<BlockState>(
                        Block.BLOCK_STATE_REGISTRY,
                        Blocks.AIR.defaultBlockState(),
                        PalettedContainer.Strategy.SECTION_STATES);
                sections[i] = new LevelChunkSection(emptyStates, sections[i].getBiomes());
            }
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

            Heightmap.primeHeightmaps(liveChunk, EnumSet.of(
                    Heightmap.Types.MOTION_BLOCKING,
                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    Heightmap.Types.OCEAN_FLOOR,
                    Heightmap.Types.WORLD_SURFACE));
        }

        // ==================== PHASE 3: GLOBAL BE, ENTITY, TICKS & LOAD ====================
        List<BlockPos> redstonePositions = new ArrayList<BlockPos>();
        for (ChunkSnapshotEntry entry : batch) {
            LevelChunk liveChunk = entry.liveChunk;
            CompoundTag chunkRoot = entry.chunkRoot;

            // 3a. Restore BlockEntities via addAndRegisterBlockEntity (restores Ticker + GameEventListener + onLoad!)
            ListTag beList = chunkRoot.getList("block_entities", Tag.TAG_COMPOUND);
            for (int i = 0; i < beList.size(); i++) {
                CompoundTag beTag = beList.getCompound(i);
                try {
                    BlockPos pos = new BlockPos(beTag.getInt("x"), beTag.getInt("y"), beTag.getInt("z"));
                    BlockEntity be = BlockEntity.loadStatic(pos, liveChunk.getBlockState(pos), beTag);
                    if (be != null) {
                        liveChunk.addAndRegisterBlockEntity(be);
                        notifyPositions.add(pos.immutable());
                    }
                } catch (Throwable t) {
                    EasyRollbackMod.LOGGER.warn("Failed to restore 1.20.1 BlockEntity", t);
                }
            }

            // 3b. Restore non-player Entities
            if (entry.restoreEntities
                    && entry.entityChunkTag != null
                    && entry.entityChunkTag.contains("Entities", Tag.TAG_LIST)) {
                ListTag entList = entry.entityChunkTag.getList("Entities", Tag.TAG_COMPOUND);
                EntityType.loadEntitiesRecursive(entList, level).forEach(ent -> {
                    if (!(ent instanceof Player)) {
                        level.addFreshEntity(ent);
                    }
                });
            }

            // 3c. Restore scheduled block ticks
            if (chunkRoot.contains("block_ticks", Tag.TAG_LIST)) {
                ListTag tickList = chunkRoot.getList("block_ticks", Tag.TAG_COMPOUND);
                for (int i = 0; i < tickList.size(); i++) {
                    CompoundTag tickTag = tickList.getCompound(i);
                    ResourceLocation rl = ResourceLocation.tryParse(tickTag.getString("i"));
                    if (rl != null) {
                        BuiltInRegistries.BLOCK.getOptional(rl).ifPresent(block -> {
                            BlockPos pos = new BlockPos(tickTag.getInt("x"), tickTag.getInt("y"), tickTag.getInt("z"));
                            level.scheduleTick(pos, block, tickTag.getInt("t"), TickPriority.byValue(tickTag.getInt("p")));
                        });
                    }
                }
            }

            collectPowerAndBorderPositions(level, liveChunk, redstonePositions, notifyChunkBorders);
            liveChunk.setUnsaved(true);
            outModifiedChunks.add(liveChunk);
        }

        for (LevelChunk liveChunk : outModifiedChunks) {
            try {
                MinecraftForge.EVENT_BUS.post(new ChunkEvent.Load(liveChunk, false));
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.warn("Mod ChunkEvent.Load listener threw during hot rollback", t);
            }
        }

        // ==================== PHASE 4: IMMEDIATE NEIGHBOR REFRESH ====================
        fireNeighborUpdates(level, notifyPositions);
        fireNeighborUpdates(level, redstonePositions);

        return notifyPositions;
    }

    private static void collectPowerAndBorderPositions(
            ServerLevel level,
            LevelChunk chunk,
            List<BlockPos> outPositions,
            boolean includePerimeter) {
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        int minSectionY = level.getMinSection();
        LevelChunkSection[] sections = chunk.getSections();
        for (int s = 0; s < sections.length; s++) {
            LevelChunkSection sec = sections[s];
            if (sec == null || sec.hasOnlyAir()) {
                continue;
            }
            int baseY = (minSectionY + s) << 4;
            for (int ly = 0; ly < 16; ly++) {
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        BlockState state = sec.getBlockState(lx, ly, lz);
                        boolean isBorder = includePerimeter && (lx == 0 || lx == 15 || lz == 0 || lz == 15);
                        if (state.isSignalSource() || (isBorder && state.hasBlockEntity())) {
                            outPositions.add(new BlockPos(baseX + lx, baseY + ly, baseZ + lz));
                        }
                    }
                }
            }
        }
    }

    private static void fireNeighborUpdates(ServerLevel level, List<BlockPos> positions) {
        for (int i = 0; i < positions.size(); i++) {
            BlockPos pos = positions.get(i);
            try {
                if (level.isLoaded(pos)) {
                    Block block = level.getBlockState(pos).getBlock();
                    level.updateNeighborsAt(pos, block);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void schedulePostRollbackGridRefresh(final ServerLevel level, final List<BlockPos> bePositions) {
        if (bePositions == null || bePositions.isEmpty()) {
            return;
        }
        final List<BlockPos> snapshotPositions = new ArrayList<BlockPos>(bePositions);

        PendingRollbackScheduler.INSTANCE.scheduleFollowUp(2, () -> {
            fireNeighborUpdates(level, snapshotPositions);
            for (int i = 0; i < snapshotPositions.size(); i++) {
                BlockPos pos = snapshotPositions.get(i);
                if (level.isLoaded(pos)) {
                    BlockState state = level.getBlockState(pos);
                    level.sendBlockUpdated(pos, state, state, 3);
                }
            }
        });

        PendingRollbackScheduler.INSTANCE.scheduleFollowUp(10, () -> {
            for (int i = 0; i < snapshotPositions.size(); i++) {
                BlockPos pos = snapshotPositions.get(i);
                if (!level.isLoaded(pos)) {
                    continue;
                }
                BlockState state = level.getBlockState(pos);
                level.sendBlockUpdated(pos, state, state, 3);
                BlockEntity be = level.getBlockEntity(pos);
                if (be != null) {
                    try {
                        Packet<?> pkt = be.getUpdatePacket();
                        if (pkt != null) {
                            ChunkPos cp = new ChunkPos(pos);
                            level.getChunkSource().chunkMap.getPlayers(cp, false)
                                    .forEach(player -> player.connection.send(pkt));
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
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
        Set<ChunkPos> unique = new LinkedHashSet<ChunkPos>();
        ChunkMap chunkMap = level.getChunkSource().chunkMap;
        try {
            // Scan ALL ChunkHolder maps (updatingChunkMap, visibleChunkMap, pendingUnloads)
            // and include both ticking AND non-ticking FULL border chunks!
            for (Field f : ChunkMap.class.getDeclaredFields()) {
                if (Long2ObjectLinkedOpenHashMap.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Long2ObjectLinkedOpenHashMap map = (Long2ObjectLinkedOpenHashMap) f.get(chunkMap);
                    if (map != null) {
                        for (Object val : map.values()) {
                            if (val instanceof ChunkHolder) {
                                ChunkHolder holder = (ChunkHolder) val;
                                LevelChunk c = holder.getFullChunk();
                                if (c == null) {
                                    ChunkAccess last = holder.getLastAvailable();
                                    if (last instanceof LevelChunk && !(last instanceof ImposterProtoChunk)) {
                                        c = (LevelChunk) last;
                                    }
                                }
                                if (c != null) {
                                    unique.add(c.getPos());
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("Fallback loaded-chunk scan via players", t);
        }
        for (ServerPlayer p : level.players()) {
            int cx = Mth.floor(p.getX()) >> 4;
            int cz = Mth.floor(p.getZ()) >> 4;
            for (int dx = -16; dx <= 16; dx++) {
                for (int dz = -16; dz <= 16; dz++) {
                    if (level.getChunkSource().getChunkNow(cx + dx, cz + dz) != null) {
                        unique.add(new ChunkPos(cx + dx, cz + dz));
                    }
                }
            }
        }
        return new ArrayList<ChunkPos>(unique);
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
