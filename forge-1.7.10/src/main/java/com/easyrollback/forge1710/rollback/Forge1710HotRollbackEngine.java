package com.easyrollback.forge1710.rollback;

import com.easyrollback.core.backup.BackupArchiveLayout;
import com.easyrollback.core.backup.McaBackupEngine;
import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.core.rollback.RollbackAreaCalculator;
import com.easyrollback.forge1710.EasyRollbackMod;
import com.easyrollback.forge1710.backup.Forge1710WorldStorageHelper;
import com.easyrollback.forge1710.config.EasyRollbackConfig;
import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S21PacketChunkData;
import net.minecraft.network.play.server.S26PacketMapChunkBulk;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.MathHelper;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.AnvilChunkLoader;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.event.world.ChunkEvent;

/**
 * Forge 1.7.10 hot-rollback engine (Three-Phase Atomic Grid-Safe Edition).
 *
 * <p>Uses a three-phase commit across all affected chunks so multi-chunk power/data grids
 * (AE2 ME networks, IC2 EnergyNet, EnderIO conduits, Mekanism cables, Thermal ducts,
 * redstone circuits) never initialize against half-old/half-new neighbors:
 * <ol>
 *   <li><strong>Pre-Read</strong>: Decode archived block sections and raw chunk NBT via
 *       {@link AnvilChunkLoader#loadChunk__Async} without instantiating or validating any
 *       {@link TileEntity} prematurely.</li>
 *   <li><strong>Phase 1 (Global Clean Unload)</strong>: Fire {@link ChunkEvent.Unload},
 *       unload/invalidate all old {@link TileEntity}s and non-player {@link Entity}s, and
 *       drain stale scheduled block ticks across every target chunk first.</li>
 *   <li><strong>Phase 2 (Global Block &amp; Light Write)</strong>: Apply all block storage
 *       arrays (including 12-bit modded {@code Add} IDs), biomes, heightmaps, and skylight
 *       across every target chunk before any {@link TileEntity} is created.</li>
 *   <li><strong>Phase 3 (Global TE/Entity/Tick Restore)</strong>: Create and register all
 *       restored {@link TileEntity}s, non-player {@link Entity}s, and {@code TileTicks},
 *       then fire {@link ChunkEvent.Load} across all restored chunks and wake any archived
 *       force-loaded remote chunks.</li>
 *   <li><strong>Phase 4 (Immediate + T+2/T+10 Grid Handshake)</strong>: Trigger neighbor
 *       block updates on restored TileEntities, redstone power sources, and rollback borders,
 *       and schedule T+2 / T+10 follow-up handshakes after AE2 {@code TickHandler.onReady()}
 *       and tech-mod first-tick network builders complete.</li>
 * </ol>
 */
public final class Forge1710HotRollbackEngine {

    private static final int MAX_BULK_CHUNKS = 5;

    private static final class ChunkSnapshotEntry {
        final Chunk liveChunk;
        final Chunk decodedBlocksChunk;
        final NBTTagCompound levelTag;

        ChunkSnapshotEntry(Chunk liveChunk, Chunk decodedBlocksChunk, NBTTagCompound levelTag) {
            this.liveChunk = liveChunk;
            this.decodedBlocksChunk = decodedBlocksChunk;
            this.levelTag = levelTag;
        }
    }

    private final McaBackupEngine backupEngine;

    public Forge1710HotRollbackEngine(McaBackupEngine backupEngine) {
        this.backupEngine = backupEngine;
    }

    public static void registerChunkLoadingCallback() {
        ForgeChunkManager.setForcedChunkLoadingCallback(
                EasyRollbackMod.instance,
                new ForgeChunkManager.LoadingCallback() {
                    @Override
                    public void ticketsLoaded(List<ForgeChunkManager.Ticket> tickets, World world) {
                        for (ForgeChunkManager.Ticket ticket : tickets) {
                            ForgeChunkManager.releaseTicket(ticket);
                        }
                    }
                });
    }

    public RollbackResult rollbackDimension(
            WorldServer world,
            File archiveRoot,
            int archiveDimId,
            String backupId) {
        return rollbackDimension(world, archiveRoot, archiveDimId, backupId, null);
    }

    @SuppressWarnings("unchecked")
    public RollbackResult rollbackDimension(
            WorldServer world,
            File archiveRoot,
            int archiveDimId,
            String backupId,
            List<int[]> forcedChunkHints) {
        if (world == null || world.theChunkProviderServer == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.dim_not_loaded"));
        }
        int dimId = world.provider.dimensionId;
        if (EasyRollbackConfig.isDimensionBlacklisted(dimId)) {
            return RollbackResult.fail(LangText.of("easyrollback.err.dim_blacklisted", Integer.valueOf(dimId)));
        }
        BackupArchiveLayout layout = backupEngine.getArchiveLayout();

        List<ForgeChunkManager.Ticket> acquiredTickets = new ArrayList<ForgeChunkManager.Ticket>();
        List<Chunk> modifiedChunks = new ArrayList<Chunk>();

        ChunkFreezeGuard.INSTANCE.freezeDimension(dimId);
        try {
            // 1. Collect all currently loaded chunks & pin with temporary Loading Tickets
            List<ChunkCoordIntPair> targetCoords = collectLoadedCoords(world);
            pinChunksWithTickets(world, targetCoords, acquiredTickets);

            // 2. Flush pending writes & release RegionFileCache locks
            Forge1710WorldStorageHelper.flushWorldToDisk(world);
            Forge1710WorldStorageHelper.releaseRegionFileLocks();

            // 3. Replace all MCA files on disk so unloaded chunks are restored too
            File targetRegionDir = Forge1710WorldStorageHelper.getDimensionRegionDir(world);
            backupEngine.restoreMcaFiles(archiveRoot, archiveDimId, backupId, targetRegionDir, null);

            // 4. Pre-read archived chunks (blocks + raw NBT only, no premature TE validate!)
            List<ChunkSnapshotEntry> batch = new ArrayList<ChunkSnapshotEntry>(targetCoords.size());
            Map<File, AnvilChunkLoader> loaderCache = new HashMap<File, AnvilChunkLoader>();
            for (ChunkCoordIntPair coord : targetCoords) {
                if (!world.theChunkProviderServer.chunkExists(coord.chunkXPos, coord.chunkZPos)) {
                    continue;
                }
                String mcaName = RollbackAreaCalculator.getMcaFileName(coord.chunkXPos, coord.chunkZPos);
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
                File snapshotDimDir = readableMca.getParentFile().getParentFile();
                AnvilChunkLoader loader = loaderCache.get(snapshotDimDir);
                if (loader == null) {
                    loader = new AnvilChunkLoader(snapshotDimDir);
                    loaderCache.put(snapshotDimDir, loader);
                }
                Object[] asyncData = loader.loadChunk__Async(world, coord.chunkXPos, coord.chunkZPos);
                if (asyncData != null
                        && asyncData.length >= 2
                        && asyncData[0] instanceof Chunk
                        && asyncData[1] instanceof NBTTagCompound) {
                    Chunk liveChunk = world.theChunkProviderServer.provideChunk(coord.chunkXPos, coord.chunkZPos);
                    NBTTagCompound rootTag = (NBTTagCompound) asyncData[1];
                    batch.add(new ChunkSnapshotEntry(
                            liveChunk,
                            (Chunk) asyncData[0],
                            rootTag.getCompoundTag("Level")));
                }
            }
            Forge1710WorldStorageHelper.releaseRegionFileLocks();

            // 5. Three-phase atomic hot swap across all loaded chunks
            List<int[]> restoredTeCoords = applyBatchThreePhase(world, batch, modifiedChunks, false);

            // 6. Wake any force-loaded remote chunks (e.g. remote power plant / chunk loader)
            if (forcedChunkHints != null && !forcedChunkHints.isEmpty()) {
                for (int[] fc : forcedChunkHints) {
                    if (fc != null && fc.length >= 2
                            && !world.theChunkProviderServer.chunkExists(fc[0], fc[1])) {
                        try {
                            Chunk woken = world.theChunkProviderServer.provideChunk(fc[0], fc[1]);
                            if (woken != null) {
                                collectChunkTileEntityCoords(woken, restoredTeCoords);
                            }
                        } catch (Throwable t) {
                            EasyRollbackMod.LOGGER.warn("Failed to wake forced chunk " + fc[0] + "," + fc[1], t);
                        }
                    }
                }
            }

            // 7. Resend chunks to players & schedule T+2 / T+10 post-onReady grid handshakes
            syncModifiedChunksToPlayers(world, modifiedChunks);
            schedulePostRollbackGridRefresh(world, restoredTeCoords);

            return RollbackResult.ok(
                    LangText.of(
                            "easyrollback.ok.rollback_done",
                            Integer.valueOf(modifiedChunks.size()),
                            Integer.valueOf(0)),
                    modifiedChunks.size());
        } catch (Exception e) {
            EasyRollbackMod.LOGGER.error("Hot rollback failed in dim " + dimId, e);
            return RollbackResult.fail(LangText.of("easyrollback.err.rollback_failed", e.getMessage()));
        } finally {
            for (ForgeChunkManager.Ticket ticket : acquiredTickets) {
                for (ChunkCoordIntPair pair : new HashSet<ChunkCoordIntPair>(ticket.getChunkList())) {
                    ForgeChunkManager.unforceChunk(ticket, pair);
                }
                ForgeChunkManager.releaseTicket(ticket);
            }
            ChunkFreezeGuard.INSTANCE.unfreezeDimension(dimId);
        }
    }

    /**
     * Rolls back only the specified chunk bounds from a self-contained partial-chunk snapshot,
     * leaving all outside chunks and player inventories untouched.
     */
    public RollbackResult rollbackPartialChunks(
            WorldServer world,
            File partialSnapshotDir,
            int minChunkX,
            int maxChunkX,
            int minChunkZ,
            int maxChunkZ) {
        if (world == null || world.theChunkProviderServer == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.dim_not_loaded"));
        }
        int dimId = world.provider.dimensionId;
        if (EasyRollbackConfig.isDimensionBlacklisted(dimId)) {
            return RollbackResult.fail(LangText.of("easyrollback.err.dim_blacklisted", Integer.valueOf(dimId)));
        }

        int x0 = Math.min(minChunkX, maxChunkX);
        int x1 = Math.max(minChunkX, maxChunkX);
        int z0 = Math.min(minChunkZ, maxChunkZ);
        int z1 = Math.max(minChunkZ, maxChunkZ);

        List<ChunkCoordIntPair> targetCoords = new ArrayList<ChunkCoordIntPair>();
        for (int cx = x0; cx <= x1; cx++) {
            for (int cz = z0; cz <= z1; cz++) {
                targetCoords.add(new ChunkCoordIntPair(cx, cz));
            }
        }

        List<ForgeChunkManager.Ticket> acquiredTickets = new ArrayList<ForgeChunkManager.Ticket>();
        List<Chunk> modifiedChunks = new ArrayList<Chunk>();

        ChunkFreezeGuard.INSTANCE.freezeDimension(dimId);
        try {
            pinChunksWithTickets(world, targetCoords, acquiredTickets);

            AnvilChunkLoader loader = new AnvilChunkLoader(partialSnapshotDir);
            List<ChunkSnapshotEntry> batch = new ArrayList<ChunkSnapshotEntry>(targetCoords.size());
            for (ChunkCoordIntPair coord : targetCoords) {
                Chunk liveChunk = world.theChunkProviderServer.provideChunk(coord.chunkXPos, coord.chunkZPos);
                Object[] asyncData = loader.loadChunk__Async(world, coord.chunkXPos, coord.chunkZPos);
                if (liveChunk != null
                        && asyncData != null
                        && asyncData.length >= 2
                        && asyncData[0] instanceof Chunk
                        && asyncData[1] instanceof NBTTagCompound) {
                    NBTTagCompound rootTag = (NBTTagCompound) asyncData[1];
                    batch.add(new ChunkSnapshotEntry(
                            liveChunk,
                            (Chunk) asyncData[0],
                            rootTag.getCompoundTag("Level")));
                }
            }
            Forge1710WorldStorageHelper.releaseRegionFileLocks();

            List<int[]> restoredTeCoords = applyBatchThreePhase(world, batch, modifiedChunks, true);

            Forge1710WorldStorageHelper.flushWorldToDisk(world);
            Forge1710WorldStorageHelper.releaseRegionFileLocks();
            syncModifiedChunksToPlayers(world, modifiedChunks);
            schedulePostRollbackGridRefresh(world, restoredTeCoords);

            return RollbackResult.ok(
                    LangText.of(
                            "easyrollback.ok.partial_rollback_done",
                            Integer.valueOf(dimId),
                            Integer.valueOf(modifiedChunks.size())),
                    modifiedChunks.size());
        } catch (Exception e) {
            EasyRollbackMod.LOGGER.error("Partial-chunk hot rollback failed in dim " + dimId, e);
            return RollbackResult.fail(LangText.of("easyrollback.err.rollback_failed", e.getMessage()));
        } finally {
            for (ForgeChunkManager.Ticket ticket : acquiredTickets) {
                for (ChunkCoordIntPair pair : new HashSet<ChunkCoordIntPair>(ticket.getChunkList())) {
                    ForgeChunkManager.unforceChunk(ticket, pair);
                }
                ForgeChunkManager.releaseTicket(ticket);
            }
            ChunkFreezeGuard.INSTANCE.unfreezeDimension(dimId);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static List<int[]> applyBatchThreePhase(
            WorldServer world,
            List<ChunkSnapshotEntry> batch,
            List<Chunk> outModifiedChunks,
            boolean notifyChunkBorders) {
        List<int[]> notifyCoords = new ArrayList<int[]>();
        if (batch.isEmpty()) {
            return notifyCoords;
        }

        // ==================== PHASE 1: GLOBAL CLEAN UNLOAD ====================
        Set<TileEntity> removedTes = Collections.newSetFromMap(new IdentityHashMap<TileEntity, Boolean>());
        for (ChunkSnapshotEntry entry : batch) {
            Chunk liveChunk = entry.liveChunk;
            try {
                MinecraftForge.EVENT_BUS.post(new ChunkEvent.Unload(liveChunk));
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.warn("Mod ChunkEvent.Unload listener threw during hot rollback", t);
            }

            List<TileEntity> oldTileEntities = new ArrayList<TileEntity>(liveChunk.chunkTileEntityMap.values());
            for (TileEntity oldTe : oldTileEntities) {
                if (oldTe == null) {
                    continue;
                }
                removedTes.add(oldTe);
                try {
                    oldTe.onChunkUnload();
                } catch (Throwable t) {
                    EasyRollbackMod.LOGGER.warn("Failed onChunkUnload on old TileEntity", t);
                }
                try {
                    oldTe.invalidate();
                } catch (Throwable t) {
                    EasyRollbackMod.LOGGER.warn("Failed invalidate on old TileEntity", t);
                }
            }
            liveChunk.chunkTileEntityMap.clear();

            for (int slice = 0; slice < liveChunk.entityLists.length; slice++) {
                List<Entity> sliceList = new ArrayList<Entity>(liveChunk.entityLists[slice]);
                for (Entity ent : sliceList) {
                    if (!(ent instanceof EntityPlayer)) {
                        try {
                            if (ent.riddenByEntity != null && !(ent.riddenByEntity instanceof EntityPlayer)) {
                                ent.riddenByEntity.mountEntity(null);
                            }
                            if (ent.ridingEntity != null) {
                                ent.mountEntity(null);
                            }
                            ent.setDead();
                            liveChunk.removeEntityAtIndex(ent, slice);
                            world.loadedEntityList.remove(ent);
                            world.onEntityRemoved(ent);
                        } catch (Throwable t) {
                            EasyRollbackMod.LOGGER.warn("Failed to remove old entity during hot rollback", t);
                        }
                    }
                }
            }

            // Purge stale scheduled block ticks in this chunk before applying new blocks
            try {
                world.getPendingBlockUpdates(liveChunk, true);
            } catch (Throwable ignored) {
            }
        }

        if (!removedTes.isEmpty()) {
            world.loadedTileEntityList.removeAll(removedTes);
            purgePrivateTileEntityQueues(world, removedTes);
        }

        // ==================== PHASE 2: GLOBAL BLOCK & LIGHT WRITE ====================
        for (ChunkSnapshotEntry entry : batch) {
            Chunk liveChunk = entry.liveChunk;
            Chunk archivedChunk = entry.decodedBlocksChunk;

            ExtendedBlockStorage[] archivedStorage = archivedChunk.getBlockStorageArray();
            ExtendedBlockStorage[] copiedStorage = new ExtendedBlockStorage[archivedStorage.length];
            System.arraycopy(archivedStorage, 0, copiedStorage, 0, archivedStorage.length);
            liveChunk.setStorageArrays(copiedStorage);

            byte[] archivedBiomes = archivedChunk.getBiomeArray();
            if (archivedBiomes != null) {
                liveChunk.setBiomeArray(archivedBiomes.clone());
            }

            if (archivedChunk.heightMap != null && liveChunk.heightMap != null) {
                System.arraycopy(
                        archivedChunk.heightMap,
                        0,
                        liveChunk.heightMap,
                        0,
                        Math.min(archivedChunk.heightMap.length, liveChunk.heightMap.length));
            }
            if (archivedChunk.precipitationHeightMap != null && liveChunk.precipitationHeightMap != null) {
                System.arraycopy(
                        archivedChunk.precipitationHeightMap,
                        0,
                        liveChunk.precipitationHeightMap,
                        0,
                        Math.min(archivedChunk.precipitationHeightMap.length, liveChunk.precipitationHeightMap.length));
            }
            liveChunk.isTerrainPopulated = archivedChunk.isTerrainPopulated;
            liveChunk.isLightPopulated = archivedChunk.isLightPopulated;
            liveChunk.inhabitedTime = archivedChunk.inhabitedTime;
            liveChunk.generateSkylightMap();
        }

        // ==================== PHASE 3: GLOBAL TE, ENTITY, TILETICK & LOAD ====================
        List<int[]> redstoneCoords = new ArrayList<int[]>();
        for (ChunkSnapshotEntry entry : batch) {
            Chunk liveChunk = entry.liveChunk;
            NBTTagCompound levelTag = entry.levelTag;

            if (levelTag != null) {
                // 3a. Restore TileEntities (100% original mod NBT; validated ONCE cleanly)
                NBTTagList teList = levelTag.getTagList("TileEntities", Constants.NBT.TAG_COMPOUND);
                for (int i = 0; i < teList.tagCount(); i++) {
                    NBTTagCompound teTag = teList.getCompoundTagAt(i);
                    try {
                        TileEntity te = TileEntity.createAndLoadEntity(teTag);
                        if (te != null) {
                            liveChunk.addTileEntity(te);
                            notifyCoords.add(new int[] {te.xCoord, te.yCoord, te.zCoord});
                        }
                    } catch (Throwable t) {
                        EasyRollbackMod.LOGGER.warn("Failed to restore 1.7.10 TileEntity", t);
                    }
                }

                // 3b. Restore non-player Entities (including Riding stacks)
                NBTTagList entList = levelTag.getTagList("Entities", Constants.NBT.TAG_COMPOUND);
                for (int i = 0; i < entList.tagCount(); i++) {
                    NBTTagCompound entTag = entList.getCompoundTagAt(i);
                    try {
                        spawnArchivedEntityChain(world, entTag);
                    } catch (Throwable t) {
                        EasyRollbackMod.LOGGER.warn("Failed to respawn archived 1.7.10 entity", t);
                    }
                }

                // 3c. Restore scheduled block ticks (TileTicks)
                if (levelTag.hasKey("TileTicks", Constants.NBT.TAG_LIST)) {
                    NBTTagList tickList = levelTag.getTagList("TileTicks", Constants.NBT.TAG_COMPOUND);
                    for (int i = 0; i < tickList.tagCount(); i++) {
                        NBTTagCompound tickTag = tickList.getCompoundTagAt(i);
                        Block block = Block.getBlockById(tickTag.getInteger("i"));
                        if (block != null) {
                            world.func_147446_b(
                                    tickTag.getInteger("x"),
                                    tickTag.getInteger("y"),
                                    tickTag.getInteger("z"),
                                    block,
                                    tickTag.getInteger("t"),
                                    tickTag.getInteger("p"));
                        }
                    }
                }
            }

            collectPowerAndBorderCoords(liveChunk, redstoneCoords, notifyChunkBorders);
            liveChunk.setChunkModified();
            outModifiedChunks.add(liveChunk);
        }

        // Fire ChunkEvent.Load only AFTER all target chunks have their TileEntities attached
        for (Chunk liveChunk : outModifiedChunks) {
            try {
                MinecraftForge.EVENT_BUS.post(new ChunkEvent.Load(liveChunk));
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.warn("Mod ChunkEvent.Load listener threw during hot rollback", t);
            }
        }

        // ==================== PHASE 4: IMMEDIATE NEIGHBOR REFRESH ====================
        fireNeighborUpdates(world, notifyCoords);
        fireNeighborUpdates(world, redstoneCoords);

        return notifyCoords;
    }

    private static void spawnArchivedEntityChain(WorldServer world, NBTTagCompound entTag) {
        Entity root = EntityList.createEntityFromNBT(entTag, world);
        if (root == null || root instanceof EntityPlayer) {
            return;
        }
        root.isDead = false;
        world.spawnEntityInWorld(root);

        Entity currentRider = root;
        NBTTagCompound currentTag = entTag;
        while (currentTag.hasKey("Riding", Constants.NBT.TAG_COMPOUND)) {
            NBTTagCompound mountTag = currentTag.getCompoundTag("Riding");
            Entity mount = EntityList.createEntityFromNBT(mountTag, world);
            if (mount == null || mount instanceof EntityPlayer) {
                break;
            }
            mount.isDead = false;
            world.spawnEntityInWorld(mount);
            currentRider.mountEntity(mount);
            currentRider = mount;
            currentTag = mountTag;
        }
    }

    @SuppressWarnings("rawtypes")
    private static void purgePrivateTileEntityQueues(WorldServer world, Set<TileEntity> removedTes) {
        for (Field f : World.class.getDeclaredFields()) {
            if (List.class.isAssignableFrom(f.getType())) {
                String name = f.getName();
                if ("addedTileEntityList".equals(name)
                        || "field_147484_a".equals(name)
                        || "field_147483_b".equals(name)) {
                    try {
                        f.setAccessible(true);
                        List list = (List) f.get(world);
                        if (list != null && !list.isEmpty()) {
                            list.removeAll(removedTes);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void collectChunkTileEntityCoords(Chunk chunk, List<int[]> outCoords) {
        for (Object obj : chunk.chunkTileEntityMap.values()) {
            if (obj instanceof TileEntity) {
                TileEntity te = (TileEntity) obj;
                outCoords.add(new int[] {te.xCoord, te.yCoord, te.zCoord});
            }
        }
    }

    private static void collectPowerAndBorderCoords(
            Chunk chunk,
            List<int[]> outCoords,
            boolean includePerimeter) {
        int baseX = chunk.xPosition << 4;
        int baseZ = chunk.zPosition << 4;
        ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
        for (int s = 0; s < sections.length; s++) {
            ExtendedBlockStorage sec = sections[s];
            if (sec == null || sec.isEmpty()) {
                continue;
            }
            int baseY = sec.getYLocation();
            for (int ly = 0; ly < 16; ly++) {
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        Block b = sec.getBlockByExtId(lx, ly, lz);
                        boolean isBorder = includePerimeter && (lx == 0 || lx == 15 || lz == 0 || lz == 15);
                        if (b != null && (b.canProvidePower() || (isBorder && b.hasTileEntity(sec.getExtBlockMetadata(lx, ly, lz))))) {
                            outCoords.add(new int[] {baseX + lx, baseY + ly, baseZ + lz});
                        }
                    }
                }
            }
        }
    }

    private static void fireNeighborUpdates(WorldServer world, List<int[]> coords) {
        for (int i = 0; i < coords.size(); i++) {
            int[] pos = coords.get(i);
            try {
                if (world.blockExists(pos[0], pos[1], pos[2])) {
                    Block block = world.getBlock(pos[0], pos[1], pos[2]);
                    world.notifyBlocksOfNeighborChange(pos[0], pos[1], pos[2], block);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void schedulePostRollbackGridRefresh(final WorldServer world, final List<int[]> teCoords) {
        if (teCoords == null || teCoords.isEmpty()) {
            return;
        }
        final List<int[]> snapshotCoords = new ArrayList<int[]>(teCoords);

        // T+2 ticks: runs right after AE2 TickHandler.onReady() & IC2/Mekanism T+1 grid builders
        PendingRollbackScheduler.INSTANCE.scheduleFollowUp(2, new Runnable() {
            @Override
            public void run() {
                fireNeighborUpdates(world, snapshotCoords);
                for (int i = 0; i < snapshotCoords.size(); i++) {
                    int[] pos = snapshotCoords.get(i);
                    if (world.blockExists(pos[0], pos[1], pos[2])) {
                        world.markBlockForUpdate(pos[0], pos[1], pos[2]);
                    }
                }
            }
        });

        // T+10 ticks: re-sync TileEntity packets & client render state once AE2 channels/power boot
        PendingRollbackScheduler.INSTANCE.scheduleFollowUp(10, new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < snapshotCoords.size(); i++) {
                    int[] pos = snapshotCoords.get(i);
                    if (!world.blockExists(pos[0], pos[1], pos[2])) {
                        continue;
                    }
                    world.markBlockForUpdate(pos[0], pos[1], pos[2]);
                    TileEntity te = world.getTileEntity(pos[0], pos[1], pos[2]);
                    if (te != null) {
                        try {
                            Packet pkt = te.getDescriptionPacket();
                            if (pkt != null) {
                                int cx = pos[0] >> 4;
                                int cz = pos[2] >> 4;
                                for (Object pObj : world.playerEntities) {
                                    if (pObj instanceof EntityPlayerMP) {
                                        EntityPlayerMP p = (EntityPlayerMP) pObj;
                                        if (world.getPlayerManager().isPlayerWatchingChunk(p, cx, cz)) {
                                            p.playerNetServerHandler.sendPacket(pkt);
                                        }
                                    }
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static List<ChunkCoordIntPair> collectLoadedCoords(WorldServer world) {
        List<ChunkCoordIntPair> coords = new ArrayList<ChunkCoordIntPair>();
        List<Chunk> loaded = new ArrayList<Chunk>(world.theChunkProviderServer.loadedChunks);
        for (Chunk c : loaded) {
            coords.add(new ChunkCoordIntPair(c.xPosition, c.zPosition));
        }
        return coords;
    }

    private static void pinChunksWithTickets(
            WorldServer world,
            List<ChunkCoordIntPair> coords,
            List<ForgeChunkManager.Ticket> outTickets) {
        ForgeChunkManager.Ticket currentTicket = null;
        int usedInTicket = 0;
        int maxDepth = 200;

        for (ChunkCoordIntPair coord : coords) {
            if (currentTicket == null || usedInTicket >= maxDepth) {
                currentTicket = ForgeChunkManager.requestTicket(
                        EasyRollbackMod.instance,
                        world,
                        ForgeChunkManager.Type.NORMAL);
                if (currentTicket == null) {
                    break;
                }
                maxDepth = Math.max(1, currentTicket.getMaxChunkListDepth());
                usedInTicket = 0;
                outTickets.add(currentTicket);
            }
            ForgeChunkManager.forceChunk(currentTicket, coord);
            usedInTicket++;
        }
    }

    @SuppressWarnings("unchecked")
    private static void syncModifiedChunksToPlayers(WorldServer world, List<Chunk> modifiedChunks) {
        if (modifiedChunks.isEmpty()) {
            return;
        }

        Set<Long> modifiedKeys = new HashSet<Long>(modifiedChunks.size());
        for (Chunk c : modifiedChunks) {
            modifiedKeys.add(Long.valueOf(ChunkCoordIntPair.chunkXZ2Int(c.xPosition, c.zPosition)));
        }

        for (Object pObj : world.playerEntities) {
            if (!(pObj instanceof EntityPlayerMP)) {
                continue;
            }
            EntityPlayerMP player = (EntityPlayerMP) pObj;

            List<Chunk> watched = new ArrayList<Chunk>();
            for (Chunk c : modifiedChunks) {
                if (world.getPlayerManager().isPlayerWatchingChunk(player, c.xPosition, c.zPosition)) {
                    watched.add(c);
                }
            }

            for (int i = 0; i < watched.size(); i += MAX_BULK_CHUNKS) {
                int end = Math.min(watched.size(), i + MAX_BULK_CHUNKS);
                List<Chunk> batch = watched.subList(i, end);
                if (batch.size() == 1) {
                    player.playerNetServerHandler.sendPacket(new S21PacketChunkData(batch.get(0), true, 65535));
                } else {
                    player.playerNetServerHandler.sendPacket(new S26PacketMapChunkBulk(batch));
                }

                for (Chunk c : batch) {
                    for (Object teObj : c.chunkTileEntityMap.values()) {
                        try {
                            TileEntity te = (TileEntity) teObj;
                            Packet desc = te.getDescriptionPacket();
                            if (desc != null) {
                                player.playerNetServerHandler.sendPacket(desc);
                            }
                        } catch (Throwable t) {
                            EasyRollbackMod.LOGGER.warn("Failed to send TileEntity description packet", t);
                        }
                    }
                }
            }

            int pChunkX = MathHelper.floor_double(player.posX) >> 4;
            int pChunkZ = MathHelper.floor_double(player.posZ) >> 4;
            if (modifiedKeys.contains(Long.valueOf(ChunkCoordIntPair.chunkXZ2Int(pChunkX, pChunkZ)))) {
                int bx = MathHelper.floor_double(player.posX);
                int by = MathHelper.floor_double(player.posY);
                int bz = MathHelper.floor_double(player.posZ);
                boolean insideSolid = world.getBlock(bx, by, bz).getMaterial().isSolid()
                        || world.getBlock(bx, by + 1, bz).getMaterial().isSolid();
                boolean overVoid = by < 1 || !world.getBlock(bx, by - 1, bz).getMaterial().isSolid();
                if (insideSolid || overVoid) {
                    int safeY = world.getTopSolidOrLiquidBlock(bx, bz) + 1;
                    player.playerNetServerHandler.setPlayerLocation(
                            player.posX,
                            Math.max(1.0, safeY),
                            player.posZ,
                            player.rotationYaw,
                            player.rotationPitch);
                }
            }
        }
    }
}
