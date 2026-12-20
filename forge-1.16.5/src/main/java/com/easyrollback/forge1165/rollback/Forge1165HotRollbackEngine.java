package com.easyrollback.forge1165.rollback;

import com.easyrollback.core.backup.BackupArchiveLayout;
import com.easyrollback.core.backup.McaBackupEngine;
import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.core.rollback.RollbackAreaCalculator;
import com.easyrollback.forge1165.EasyRollbackMod;
import com.easyrollback.forge1165.backup.DimensionIdMapper;
import com.easyrollback.forge1165.backup.Forge1165WorldStorageHelper;
import com.easyrollback.forge1165.config.EasyRollbackConfig;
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
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.nbt.CompoundNBT;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.ListNBT;
import net.minecraft.network.IPacket;
import net.minecraft.network.play.server.SChunkDataPacket;
import net.minecraft.network.play.server.SUpdateLightPacket;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ClassInheritanceMultiMap;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.TickPriority;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkPrimerWrapper;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.IChunk;
import net.minecraft.world.chunk.storage.RegionFile;
import net.minecraft.world.gen.Heightmap;
import net.minecraft.world.server.ChunkHolder;
import net.minecraft.world.server.ChunkManager;
import net.minecraft.world.server.ServerWorld;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Forge 1.16.5 hot-rollback engine (Three-Phase Atomic Grid-Safe Edition).
 *
 * <p>Covers all loaded chunks (including {@code FULL} non-ticking border chunks and
 * {@code pendingUnloads}), fires {@link ChunkEvent.Unload}/{@link ChunkEvent.Load} for
 * multi-chunk grids (AE2, Mekanism, Immersive Engineering, Thermal, Powah, Pipez),
 * invalidates Forge {@code LazyOptional} capabilities cleanly, removes old entities via
 * {@link ServerWorld#despawn} to clear {@code entitiesByUuid} immediately, and performs
 * T+0 / T+2 / T+10 neighbor handshakes and client re-syncs.
 */
public final class Forge1165HotRollbackEngine {

    private static final class ChunkSnapshotEntry {
        final Chunk liveChunk;
        final CompoundNBT chunkRoot;

        ChunkSnapshotEntry(Chunk liveChunk, CompoundNBT chunkRoot) {
            this.liveChunk = liveChunk;
            this.chunkRoot = chunkRoot;
        }
    }

    private final McaBackupEngine backupEngine;

    public Forge1165HotRollbackEngine(McaBackupEngine backupEngine) {
        this.backupEngine = backupEngine;
    }

    public RollbackResult rollbackDimension(
            ServerWorld world,
            File archiveRoot,
            int archiveDimId,
            String backupId) {
        return rollbackDimension(world, archiveRoot, archiveDimId, backupId, null);
    }

    public RollbackResult rollbackDimension(
            ServerWorld world,
            File archiveRoot,
            int archiveDimId,
            String backupId,
            List<int[]> forcedChunkHints) {
        if (world == null || world.getChunkSource() == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.dim_not_loaded"));
        }
        int dimId = DimensionIdMapper.toInt(world.dimension());
        if (EasyRollbackConfig.isDimensionBlacklisted(dimId)) {
            return RollbackResult.fail(LangText.of("easyrollback.err.dim_blacklisted", Integer.valueOf(dimId)));
        }
        BackupArchiveLayout layout = backupEngine.getArchiveLayout();

        List<ChunkPos> forcedByUs = new ArrayList<ChunkPos>();
        List<Chunk> modifiedChunks = new ArrayList<Chunk>();

        ChunkFreezeGuard.INSTANCE.freezeDimension(dimId);
        try {
            List<ChunkPos> targetCoords = collectLoadedCoords(world);
            for (ChunkPos pos : targetCoords) {
                if (world.setChunkForced(pos.x, pos.z, true)) {
                    forcedByUs.add(pos);
                }
            }

            Forge1165WorldStorageHelper.flushWorldToDisk(world);
            Forge1165WorldStorageHelper.releaseRegionFileLocks(world);

            File targetRegionDir = Forge1165WorldStorageHelper.getDimensionRegionDir(world);
            backupEngine.restoreMcaFiles(archiveRoot, archiveDimId, backupId, targetRegionDir, null);

            List<ChunkSnapshotEntry> batch = new ArrayList<ChunkSnapshotEntry>(targetCoords.size());
            Map<File, RegionFile> openSnapshots = new HashMap<File, RegionFile>();
            try {
                for (ChunkPos coord : targetCoords) {
                    Chunk liveChunk = world.getChunkSource().getChunkNow(coord.x, coord.z);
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
                    RegionFile rf = openSnapshots.get(readableMca);
                    if (rf == null) {
                        rf = new RegionFile(readableMca, readableMca.getParentFile(), true);
                        openSnapshots.put(readableMca, rf);
                    }
                    CompoundNBT chunkTag = readChunkNbt(rf, coord);
                    if (chunkTag != null) {
                        batch.add(new ChunkSnapshotEntry(liveChunk, chunkTag));
                    }
                }
            } finally {
                closeAll(openSnapshots.values());
            }

            List<BlockPos> restoredTePositions = applyBatchThreePhase(world, batch, modifiedChunks, false);

            if (forcedChunkHints != null && !forcedChunkHints.isEmpty()) {
                for (int[] fc : forcedChunkHints) {
                    if (fc != null && fc.length >= 2
                            && world.getChunkSource().getChunkNow(fc[0], fc[1]) == null) {
                        try {
                            Chunk woken = world.getChunk(fc[0], fc[1]);
                            if (woken != null) {
                                restoredTePositions.addAll(woken.getBlockEntities().keySet());
                            }
                        } catch (Throwable t) {
                            EasyRollbackMod.LOGGER.warn("Failed to wake forced chunk " + fc[0] + "," + fc[1], t);
                        }
                    }
                }
            }

            syncModifiedChunksToPlayers(world, modifiedChunks);
            schedulePostRollbackGridRefresh(world, restoredTePositions);

            return RollbackResult.ok(
                    LangText.of("easyrollback.ok.rollback_done",
                            Integer.valueOf(modifiedChunks.size()), Integer.valueOf(0)),
                    modifiedChunks.size());
        } catch (Exception e) {
            EasyRollbackMod.LOGGER.error("Hot rollback failed in dim " + dimId, e);
            return RollbackResult.fail(LangText.of("easyrollback.err.rollback_failed", e.getMessage()));
        } finally {
            for (ChunkPos pos : forcedByUs) {
                world.setChunkForced(pos.x, pos.z, false);
            }
            ChunkFreezeGuard.INSTANCE.unfreezeDimension(dimId);
        }
    }

    public RollbackResult rollbackPartialChunks(
            ServerWorld world,
            File partialSnapshotDir,
            int minChunkX,
            int maxChunkX,
            int minChunkZ,
            int maxChunkZ) {
        if (world == null || world.getChunkSource() == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.dim_not_loaded"));
        }
        int dimId = DimensionIdMapper.toInt(world.dimension());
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
        List<Chunk> modifiedChunks = new ArrayList<Chunk>();

        ChunkFreezeGuard.INSTANCE.freezeDimension(dimId);
        try {
            for (ChunkPos pos : targetCoords) {
                if (world.setChunkForced(pos.x, pos.z, true)) {
                    forcedByUs.add(pos);
                }
            }

            File snapshotRegionDir = new File(partialSnapshotDir, "region");
            List<ChunkSnapshotEntry> batch = new ArrayList<ChunkSnapshotEntry>(targetCoords.size());
            Map<File, RegionFile> openSnapshots = new HashMap<File, RegionFile>();
            try {
                for (ChunkPos coord : targetCoords) {
                    Chunk liveChunk = world.getChunk(coord.x, coord.z);
                    String mcaName = RollbackAreaCalculator.getMcaFileName(coord.x, coord.z);
                    File archivedMca = new File(snapshotRegionDir, mcaName);
                    if (!archivedMca.isFile()) {
                        continue;
                    }
                    RegionFile rf = openSnapshots.get(archivedMca);
                    if (rf == null) {
                        rf = new RegionFile(archivedMca, snapshotRegionDir, true);
                        openSnapshots.put(archivedMca, rf);
                    }
                    CompoundNBT chunkTag = readChunkNbt(rf, coord);
                    if (chunkTag != null && liveChunk != null) {
                        batch.add(new ChunkSnapshotEntry(liveChunk, chunkTag));
                    }
                }
            } finally {
                closeAll(openSnapshots.values());
            }

            List<BlockPos> restoredTePositions = applyBatchThreePhase(world, batch, modifiedChunks, true);

            Forge1165WorldStorageHelper.flushWorldToDisk(world);
            Forge1165WorldStorageHelper.releaseRegionFileLocks(world);
            syncModifiedChunksToPlayers(world, modifiedChunks);
            schedulePostRollbackGridRefresh(world, restoredTePositions);

            return RollbackResult.ok(
                    LangText.of("easyrollback.ok.partial_rollback_done",
                            Integer.valueOf(dimId), Integer.valueOf(modifiedChunks.size())),
                    modifiedChunks.size());
        } catch (Exception e) {
            EasyRollbackMod.LOGGER.error("Partial-chunk hot rollback failed in dim " + dimId, e);
            return RollbackResult.fail(LangText.of("easyrollback.err.rollback_failed", e.getMessage()));
        } finally {
            for (ChunkPos pos : forcedByUs) {
                world.setChunkForced(pos.x, pos.z, false);
            }
            ChunkFreezeGuard.INSTANCE.unfreezeDimension(dimId);
        }
    }

    private static List<BlockPos> applyBatchThreePhase(
            ServerWorld world,
            List<ChunkSnapshotEntry> batch,
            List<Chunk> outModifiedChunks,
            boolean notifyChunkBorders) {
        List<BlockPos> notifyPositions = new ArrayList<BlockPos>();
        if (batch.isEmpty()) {
            return notifyPositions;
        }

        // ==================== PHASE 1: GLOBAL CLEAN UNLOAD ====================
        for (ChunkSnapshotEntry entry : batch) {
            Chunk liveChunk = entry.liveChunk;
            try {
                MinecraftForge.EVENT_BUS.post(new ChunkEvent.Unload(liveChunk));
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.warn("Mod ChunkEvent.Unload listener threw during hot rollback", t);
            }

            List<Map.Entry<BlockPos, TileEntity>> oldTes =
                    new ArrayList<Map.Entry<BlockPos, TileEntity>>(liveChunk.getBlockEntities().entrySet());
            for (Map.Entry<BlockPos, TileEntity> teEntry : oldTes) {
                BlockPos pos = teEntry.getKey();
                TileEntity oldTe = teEntry.getValue();
                if (oldTe != null) {
                    try {
                        oldTe.onChunkUnloaded();
                    } catch (Throwable t) {
                        EasyRollbackMod.LOGGER.warn("Failed onChunkUnloaded on old TileEntity", t);
                    }
                }
                // World.removeBlockEntity cleans blockEntityList, tickableBlockEntities, pendingBlockEntities & chunk
                // and calls TileEntity.setRemoved() -> invalidateCaps() automatically.
                try {
                    world.removeBlockEntity(pos);
                } catch (Throwable t) {
                    liveChunk.removeBlockEntity(pos);
                }
            }

            ClassInheritanceMultiMap<Entity>[] entitySections = liveChunk.getEntitySections();
            for (ClassInheritanceMultiMap<Entity> slice : entitySections) {
                List<Entity> copy = new ArrayList<Entity>(slice);
                for (Entity ent : copy) {
                    if (!(ent instanceof PlayerEntity)) {
                        try {
                            if (ent.isVehicle()) {
                                ent.ejectPassengers();
                            }
                            if (ent.isPassenger()) {
                                ent.stopRiding();
                            }
                            // Immediately clears entitiesByUuid so same-UUID archived entities can spawn
                            world.despawn(ent);
                        } catch (Throwable t) {
                            ent.remove();
                        }
                    }
                }
            }
        }

        // ==================== PHASE 2: GLOBAL BLOCK SECTIONS & HEIGHTMAPS ====================
        for (ChunkSnapshotEntry entry : batch) {
            Chunk liveChunk = entry.liveChunk;
            CompoundNBT levelTag = entry.chunkRoot.getCompound("Level");

            ChunkSection[] sections = liveChunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                sections[i] = null;
            }
            ListNBT sectionList = levelTag.getList("Sections", Constants.NBT.TAG_COMPOUND);
            for (int i = 0; i < sectionList.size(); i++) {
                CompoundNBT secTag = sectionList.getCompound(i);
                int y = secTag.getByte("Y") & 0xFF;
                if (y < sections.length
                        && secTag.contains("Palette", Constants.NBT.TAG_LIST)
                        && secTag.contains("BlockStates", Constants.NBT.TAG_LONG_ARRAY)) {
                    ChunkSection sec = new ChunkSection(y << 4);
                    sec.getStates().read(
                            secTag.getList("Palette", Constants.NBT.TAG_COMPOUND),
                            secTag.getLongArray("BlockStates"));
                    sec.recalcBlockCounts();
                    sections[y] = sec;
                }
            }

            Heightmap.primeHeightmaps(liveChunk, EnumSet.of(
                    Heightmap.Type.MOTION_BLOCKING,
                    Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,
                    Heightmap.Type.OCEAN_FLOOR,
                    Heightmap.Type.WORLD_SURFACE));
        }

        // ==================== PHASE 3: GLOBAL TE, ENTITY, TILETICK & LOAD ====================
        List<BlockPos> redstonePositions = new ArrayList<BlockPos>();
        for (ChunkSnapshotEntry entry : batch) {
            Chunk liveChunk = entry.liveChunk;
            CompoundNBT levelTag = entry.chunkRoot.getCompound("Level");

            // 3a. Restore TileEntities (Chunk.addBlockEntity -> World.setBlockEntity -> World.addBlockEntity -> onLoad)
            ListNBT teList = levelTag.getList("TileEntities", Constants.NBT.TAG_COMPOUND);
            for (int i = 0; i < teList.size(); i++) {
                CompoundNBT teTag = teList.getCompound(i);
                try {
                    BlockPos pos = new BlockPos(teTag.getInt("x"), teTag.getInt("y"), teTag.getInt("z"));
                    TileEntity te = TileEntity.loadStatic(liveChunk.getBlockState(pos), teTag);
                    if (te != null) {
                        liveChunk.addBlockEntity(te);
                        notifyPositions.add(pos.immutable());
                    }
                } catch (Throwable t) {
                    EasyRollbackMod.LOGGER.warn("Failed to restore 1.16.5 TileEntity", t);
                }
            }

            // 3b. Restore non-player Entities
            ListNBT entList = levelTag.getList("Entities", Constants.NBT.TAG_COMPOUND);
            for (int i = 0; i < entList.size(); i++) {
                CompoundNBT entTag = entList.getCompound(i);
                try {
                    EntityType.loadEntityRecursive(entTag, world, ent -> {
                        if (!(ent instanceof PlayerEntity)) {
                            world.addFreshEntity(ent);
                        }
                        return ent;
                    });
                } catch (Throwable t) {
                    EasyRollbackMod.LOGGER.warn("Failed to restore 1.16.5 entity", t);
                }
            }

            // 3c. Restore scheduled block ticks
            if (levelTag.contains("TileTicks", Constants.NBT.TAG_LIST)) {
                ListNBT tickList = levelTag.getList("TileTicks", Constants.NBT.TAG_COMPOUND);
                for (int i = 0; i < tickList.size(); i++) {
                    CompoundNBT tickTag = tickList.getCompound(i);
                    try {
                        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(tickTag.getString("i")));
                        if (block != null) {
                            world.getBlockTicks().scheduleTick(
                                    new BlockPos(tickTag.getInt("x"), tickTag.getInt("y"), tickTag.getInt("z")),
                                    block,
                                    tickTag.getInt("t"),
                                    TickPriority.byValue(tickTag.getInt("p")));
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }

            collectPowerAndBorderPositions(liveChunk, redstonePositions, notifyChunkBorders);
            liveChunk.setUnsaved(true);
            outModifiedChunks.add(liveChunk);
        }

        for (Chunk liveChunk : outModifiedChunks) {
            try {
                MinecraftForge.EVENT_BUS.post(new ChunkEvent.Load(liveChunk));
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.warn("Mod ChunkEvent.Load listener threw during hot rollback", t);
            }
        }

        // ==================== PHASE 4: IMMEDIATE NEIGHBOR REFRESH ====================
        fireNeighborUpdates(world, notifyPositions);
        fireNeighborUpdates(world, redstonePositions);

        return notifyPositions;
    }

    private static void collectPowerAndBorderPositions(
            Chunk chunk,
            List<BlockPos> outPositions,
            boolean includePerimeter) {
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        ChunkSection[] sections = chunk.getSections();
        for (int s = 0; s < sections.length; s++) {
            ChunkSection sec = sections[s];
            if (sec == null || sec.isEmpty()) {
                continue;
            }
            int baseY = sec.bottomBlockY();
            for (int ly = 0; ly < 16; ly++) {
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        BlockState state = sec.getBlockState(lx, ly, lz);
                        boolean isBorder = includePerimeter && (lx == 0 || lx == 15 || lz == 0 || lz == 15);
                        if (state.isSignalSource() || (isBorder && state.hasTileEntity())) {
                            outPositions.add(new BlockPos(baseX + lx, baseY + ly, baseZ + lz));
                        }
                    }
                }
            }
        }
    }

    private static void fireNeighborUpdates(ServerWorld world, List<BlockPos> positions) {
        for (int i = 0; i < positions.size(); i++) {
            BlockPos pos = positions.get(i);
            try {
                if (world.isLoaded(pos)) {
                    Block block = world.getBlockState(pos).getBlock();
                    world.updateNeighborsAt(pos, block);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void schedulePostRollbackGridRefresh(final ServerWorld world, final List<BlockPos> tePositions) {
        if (tePositions == null || tePositions.isEmpty()) {
            return;
        }
        final List<BlockPos> snapshotPositions = new ArrayList<BlockPos>(tePositions);

        PendingRollbackScheduler.INSTANCE.scheduleFollowUp(2, () -> {
            fireNeighborUpdates(world, snapshotPositions);
            for (int i = 0; i < snapshotPositions.size(); i++) {
                BlockPos pos = snapshotPositions.get(i);
                if (world.isLoaded(pos)) {
                    BlockState state = world.getBlockState(pos);
                    world.sendBlockUpdated(pos, state, state, 3);
                }
            }
        });

        PendingRollbackScheduler.INSTANCE.scheduleFollowUp(10, () -> {
            for (int i = 0; i < snapshotPositions.size(); i++) {
                BlockPos pos = snapshotPositions.get(i);
                if (!world.isLoaded(pos)) {
                    continue;
                }
                BlockState state = world.getBlockState(pos);
                world.sendBlockUpdated(pos, state, state, 3);
                TileEntity te = world.getBlockEntity(pos);
                if (te != null) {
                    try {
                        IPacket<?> pkt = te.getUpdatePacket();
                        if (pkt != null) {
                            ChunkPos cp = new ChunkPos(pos);
                            world.getChunkSource().chunkMap.getPlayers(cp, false)
                                    .forEach(player -> player.connection.send(pkt));
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }

    private static CompoundNBT readChunkNbt(RegionFile rf, ChunkPos pos) throws IOException {
        DataInputStream dis = rf.getChunkDataInputStream(pos);
        if (dis == null) {
            return null;
        }
        try {
            return CompressedStreamTools.read(dis);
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
    private static List<ChunkPos> collectLoadedCoords(ServerWorld world) {
        Set<ChunkPos> unique = new LinkedHashSet<ChunkPos>();
        ChunkManager chunkMap = world.getChunkSource().chunkMap;
        try {
            // Scan ALL ChunkHolder maps (updatingChunkMap, visibleChunkMap, pendingUnloads)
            // and include both ticking AND non-ticking FULL border chunks!
            for (Field f : ChunkManager.class.getDeclaredFields()) {
                if (Long2ObjectLinkedOpenHashMap.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Long2ObjectLinkedOpenHashMap map = (Long2ObjectLinkedOpenHashMap) f.get(chunkMap);
                    if (map != null) {
                        for (Object val : map.values()) {
                            if (val instanceof ChunkHolder) {
                                ChunkHolder holder = (ChunkHolder) val;
                                Chunk c = holder.getFullChunkFuture()
                                        .getNow(ChunkHolder.UNLOADED_LEVEL_CHUNK)
                                        .left()
                                        .orElse(null);
                                if (c == null) {
                                    IChunk last = holder.getLastAvailable();
                                    if (last instanceof Chunk && !(last instanceof ChunkPrimerWrapper)) {
                                        c = (Chunk) last;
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
        for (ServerPlayerEntity p : world.players()) {
            int cx = MathHelper.floor(p.getX()) >> 4;
            int cz = MathHelper.floor(p.getZ()) >> 4;
            for (int dx = -16; dx <= 16; dx++) {
                for (int dz = -16; dz <= 16; dz++) {
                    if (world.getChunkSource().getChunkNow(cx + dx, cz + dz) != null) {
                        unique.add(new ChunkPos(cx + dx, cz + dz));
                    }
                }
            }
        }
        return new ArrayList<ChunkPos>(unique);
    }

    private static void syncModifiedChunksToPlayers(ServerWorld world, List<Chunk> modifiedChunks) {
        if (modifiedChunks.isEmpty()) {
            return;
        }
        Set<ChunkPos> modifiedSet = new HashSet<ChunkPos>(modifiedChunks.size());
        for (Chunk c : modifiedChunks) {
            modifiedSet.add(c.getPos());
            world.getChunkSource().chunkMap.getPlayers(c.getPos(), false).forEach(player -> {
                player.connection.send(new SChunkDataPacket(c, 65535));
                player.connection.send(new SUpdateLightPacket(c.getPos(), world.getLightEngine(), true));
                for (TileEntity te : c.getBlockEntities().values()) {
                    try {
                        IPacket<?> pkt = te.getUpdatePacket();
                        if (pkt != null) {
                            player.connection.send(pkt);
                        }
                    } catch (Throwable t) {
                        EasyRollbackMod.LOGGER.warn("Failed to send TileEntity update packet", t);
                    }
                }
            });
        }

        for (ServerPlayerEntity player : world.players()) {
            ChunkPos pPos = new ChunkPos(player.blockPosition());
            if (modifiedSet.contains(pPos)) {
                int bx = MathHelper.floor(player.getX());
                int by = MathHelper.floor(player.getY());
                int bz = MathHelper.floor(player.getZ());
                boolean insideSolid = world.getBlockState(new BlockPos(bx, by, bz)).getMaterial().isSolid()
                        || world.getBlockState(new BlockPos(bx, by + 1, bz)).getMaterial().isSolid();
                boolean overVoid = by < 1 || !world.getBlockState(new BlockPos(bx, by - 1, bz)).getMaterial().isSolid();
                if (insideSolid || overVoid) {
                    int safeY = world.getHeight(Heightmap.Type.MOTION_BLOCKING, bx, bz) + 1;
                    player.connection.teleport(
                            player.getX(), Math.max(1.0, safeY), player.getZ(), player.yRot, player.xRot);
                }
            }
        }
    }
}
