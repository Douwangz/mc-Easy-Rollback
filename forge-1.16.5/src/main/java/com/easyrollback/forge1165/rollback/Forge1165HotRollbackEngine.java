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
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.storage.RegionFile;
import net.minecraft.world.gen.Heightmap;
import net.minecraft.world.server.ChunkHolder;
import net.minecraft.world.server.ChunkManager;
import net.minecraft.world.server.ServerWorld;
import net.minecraftforge.common.util.Constants;

/**
 * Forge 1.16.5 hot-rollback engine.
 *
 * <p><strong>Compatibility Disclaimer:</strong> Assumes single-threaded main server tick
 * execution. Multithreaded tick or async chunk-loading mods may conflict with region
 * handle release and live chunk replacement.
 */
public final class Forge1165HotRollbackEngine {

    private final McaBackupEngine backupEngine;

    public Forge1165HotRollbackEngine(McaBackupEngine backupEngine) {
        this.backupEngine = backupEngine;
    }

    public RollbackResult rollbackDimension(
            ServerWorld world,
            File archiveRoot,
            int archiveDimId,
            String backupId) {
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
                    RegionFile rf = openSnapshots.get(archivedMca);
                    if (rf == null) {
                        rf = new RegionFile(archivedMca, archivedMca.getParentFile(), true);
                        openSnapshots.put(archivedMca, rf);
                    }
                    CompoundNBT chunkTag = readChunkNbt(rf, coord);
                    if (chunkTag != null) {
                        applyChunkNbtToLive(world, liveChunk, chunkTag);
                        modifiedChunks.add(liveChunk);
                    }
                }
            } finally {
                closeAll(openSnapshots.values());
            }

            syncModifiedChunksToPlayers(world, modifiedChunks);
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
                        applyChunkNbtToLive(world, liveChunk, chunkTag);
                        modifiedChunks.add(liveChunk);
                    }
                }
            } finally {
                closeAll(openSnapshots.values());
            }

            Forge1165WorldStorageHelper.flushWorldToDisk(world);
            Forge1165WorldStorageHelper.releaseRegionFileLocks(world);
            syncModifiedChunksToPlayers(world, modifiedChunks);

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

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static List<ChunkPos> collectLoadedCoords(ServerWorld world) {
        List<ChunkPos> coords = new ArrayList<ChunkPos>();
        ChunkManager chunkMap = world.getChunkSource().chunkMap;
        try {
            for (Field f : ChunkManager.class.getDeclaredFields()) {
                if (Long2ObjectLinkedOpenHashMap.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Long2ObjectLinkedOpenHashMap map = (Long2ObjectLinkedOpenHashMap) f.get(chunkMap);
                    if (map != null) {
                        for (Object val : map.values()) {
                            if (val instanceof ChunkHolder) {
                                Chunk c = ((ChunkHolder) val).getTickingChunk();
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
        for (ServerPlayerEntity p : world.players()) {
            int cx = MathHelper.floor(p.getX()) >> 4;
            int cz = MathHelper.floor(p.getZ()) >> 4;
            for (int dx = -8; dx <= 8; dx++) {
                for (int dz = -8; dz <= 8; dz++) {
                    if (world.getChunkSource().getChunkNow(cx + dx, cz + dz) != null) {
                        unique.add(new ChunkPos(cx + dx, cz + dz));
                    }
                }
            }
        }
        coords.addAll(unique);
        return coords;
    }

    private static void applyChunkNbtToLive(ServerWorld world, Chunk liveChunk, CompoundNBT chunkRoot) {
        CompoundNBT levelTag = chunkRoot.getCompound("Level");

        // 1. Remove old TileEntities
        List<BlockPos> oldTePositions = new ArrayList<BlockPos>(liveChunk.getBlockEntities().keySet());
        for (BlockPos pos : oldTePositions) {
            liveChunk.removeBlockEntity(pos);
        }

        // 2. Remove old non-player entities
        ClassInheritanceMultiMap<Entity>[] entitySections = liveChunk.getEntitySections();
        for (ClassInheritanceMultiMap<Entity> slice : entitySections) {
            List<Entity> copy = new ArrayList<Entity>(slice);
            for (Entity ent : copy) {
                if (!(ent instanceof PlayerEntity)) {
                    ent.remove();
                }
            }
        }

        // 3. Apply block sections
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

        // 4. Restore TileEntities (preserving 100% of third-party mod NBT)
        ListNBT teList = levelTag.getList("TileEntities", Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < teList.size(); i++) {
            CompoundNBT teTag = teList.getCompound(i);
            try {
                BlockPos pos = new BlockPos(teTag.getInt("x"), teTag.getInt("y"), teTag.getInt("z"));
                TileEntity te = TileEntity.loadStatic(liveChunk.getBlockState(pos), teTag);
                if (te != null) {
                    liveChunk.addBlockEntity(te);
                }
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.warn("Failed to restore 1.16.5 TileEntity", t);
            }
        }

        // 5. Restore non-player Entities
        ListNBT entList = levelTag.getList("Entities", Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < entList.size(); i++) {
            CompoundNBT entTag = entList.getCompound(i);
            try {
                EntityType.loadEntityRecursive(entTag, world, ent -> {
                    world.addFreshEntity(ent);
                    return ent;
                });
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.warn("Failed to restore 1.16.5 entity", t);
            }
        }

        Heightmap.primeHeightmaps(liveChunk, EnumSet.of(
                Heightmap.Type.MOTION_BLOCKING,
                Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,
                Heightmap.Type.OCEAN_FLOOR,
                Heightmap.Type.WORLD_SURFACE));
        liveChunk.setUnsaved(true);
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
