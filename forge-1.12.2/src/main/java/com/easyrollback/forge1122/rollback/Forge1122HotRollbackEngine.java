package com.easyrollback.forge1122.rollback;

import com.easyrollback.core.backup.BackupArchiveLayout;
import com.easyrollback.core.backup.McaBackupEngine;
import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.core.rollback.RollbackAreaCalculator;
import com.easyrollback.forge1122.EasyRollbackMod;
import com.easyrollback.forge1122.backup.Forge1122WorldStorageHelper;
import com.easyrollback.forge1122.config.EasyRollbackConfig;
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
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.SPacketChunkData;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ClassInheritanceMultiMap;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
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
 * Forge 1.12.2 hot-rollback engine (Three-Phase Atomic Grid-Safe Edition).
 *
 * <p>Executes a three-phase commit across all affected chunks so multi-chunk networks
 * (AE2 ME grids, IC2 EnergyNet, Mekanism transmitters, EnderIO conduits, Thermal ducts,
 * Immersive Engineering wires, Thaumcraft aura, redstone) rebuild cleanly without stale
 * {@code tickableTileEntities} or {@code entitiesByUuid} collisions.
 */
public final class Forge1122HotRollbackEngine {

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

    public Forge1122HotRollbackEngine(McaBackupEngine backupEngine) {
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

    public RollbackResult rollbackDimension(
            WorldServer world,
            File archiveRoot,
            int archiveDimId,
            String backupId,
            List<int[]> forcedChunkHints) {
        if (world == null || world.getChunkProvider() == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.dim_not_loaded"));
        }
        int dimId = world.provider.getDimension();
        if (EasyRollbackConfig.isDimensionBlacklisted(dimId)) {
            return RollbackResult.fail(LangText.of("easyrollback.err.dim_blacklisted", Integer.valueOf(dimId)));
        }
        BackupArchiveLayout layout = backupEngine.getArchiveLayout();

        List<ForgeChunkManager.Ticket> acquiredTickets = new ArrayList<ForgeChunkManager.Ticket>();
        List<Chunk> modifiedChunks = new ArrayList<Chunk>();

        ChunkFreezeGuard.INSTANCE.freezeDimension(dimId);
        try {
            List<ChunkPos> targetCoords = collectLoadedCoords(world);
            pinChunksWithTickets(world, targetCoords, acquiredTickets);

            Forge1122WorldStorageHelper.flushWorldToDisk(world);
            Forge1122WorldStorageHelper.releaseRegionFileLocks();

            File targetRegionDir = Forge1122WorldStorageHelper.getDimensionRegionDir(world);
            backupEngine.restoreMcaFiles(archiveRoot, archiveDimId, backupId, targetRegionDir, null);

            List<ChunkSnapshotEntry> batch = new ArrayList<ChunkSnapshotEntry>(targetCoords.size());
            Map<File, AnvilChunkLoader> loaderCache = new HashMap<File, AnvilChunkLoader>();
            for (ChunkPos coord : targetCoords) {
                if (!world.getChunkProvider().chunkExists(coord.x, coord.z)) {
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

                File snapshotDimDir = readableMca.getParentFile().getParentFile();
                AnvilChunkLoader loader = loaderCache.get(snapshotDimDir);
                if (loader == null) {
                    loader = new AnvilChunkLoader(snapshotDimDir, world.getMinecraftServer().getDataFixer());
                    loaderCache.put(snapshotDimDir, loader);
                }
                Object[] asyncData = loader.loadChunk__Async(world, coord.x, coord.z);
                if (asyncData != null
                        && asyncData.length >= 2
                        && asyncData[0] instanceof Chunk
                        && asyncData[1] instanceof NBTTagCompound) {
                    Chunk liveChunk = world.getChunkProvider().provideChunk(coord.x, coord.z);
                    NBTTagCompound rootTag = (NBTTagCompound) asyncData[1];
                    batch.add(new ChunkSnapshotEntry(
                            liveChunk,
                            (Chunk) asyncData[0],
                            rootTag.getCompoundTag("Level")));
                }
            }
            Forge1122WorldStorageHelper.releaseRegionFileLocks();

            List<BlockPos> restoredTePositions = applyBatchThreePhase(world, batch, modifiedChunks, false);

            if (forcedChunkHints != null && !forcedChunkHints.isEmpty()) {
                for (int[] fc : forcedChunkHints) {
                    if (fc != null && fc.length >= 2
                            && !world.getChunkProvider().chunkExists(fc[0], fc[1])) {
                        try {
                            Chunk woken = world.getChunkProvider().provideChunk(fc[0], fc[1]);
                            if (woken != null) {
                                restoredTePositions.addAll(woken.getTileEntityMap().keySet());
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
                for (ChunkPos pair : new HashSet<ChunkPos>(ticket.getChunkList())) {
                    ForgeChunkManager.unforceChunk(ticket, pair);
                }
                ForgeChunkManager.releaseTicket(ticket);
            }
            ChunkFreezeGuard.INSTANCE.unfreezeDimension(dimId);
        }
    }

    public RollbackResult rollbackPartialChunks(
            WorldServer world,
            File partialSnapshotDir,
            int minChunkX,
            int maxChunkX,
            int minChunkZ,
            int maxChunkZ) {
        if (world == null || world.getChunkProvider() == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.dim_not_loaded"));
        }
        int dimId = world.provider.getDimension();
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

        List<ForgeChunkManager.Ticket> acquiredTickets = new ArrayList<ForgeChunkManager.Ticket>();
        List<Chunk> modifiedChunks = new ArrayList<Chunk>();

        ChunkFreezeGuard.INSTANCE.freezeDimension(dimId);
        try {
            pinChunksWithTickets(world, targetCoords, acquiredTickets);

            AnvilChunkLoader loader = new AnvilChunkLoader(partialSnapshotDir, world.getMinecraftServer().getDataFixer());
            List<ChunkSnapshotEntry> batch = new ArrayList<ChunkSnapshotEntry>(targetCoords.size());
            for (ChunkPos coord : targetCoords) {
                Chunk liveChunk = world.getChunkProvider().provideChunk(coord.x, coord.z);
                Object[] asyncData = loader.loadChunk__Async(world, coord.x, coord.z);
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
            Forge1122WorldStorageHelper.releaseRegionFileLocks();

            List<BlockPos> restoredTePositions = applyBatchThreePhase(world, batch, modifiedChunks, true);

            Forge1122WorldStorageHelper.flushWorldToDisk(world);
            Forge1122WorldStorageHelper.releaseRegionFileLocks();
            syncModifiedChunksToPlayers(world, modifiedChunks);
            schedulePostRollbackGridRefresh(world, restoredTePositions);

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
                for (ChunkPos pair : new HashSet<ChunkPos>(ticket.getChunkList())) {
                    ForgeChunkManager.unforceChunk(ticket, pair);
                }
                ForgeChunkManager.releaseTicket(ticket);
            }
            ChunkFreezeGuard.INSTANCE.unfreezeDimension(dimId);
        }
    }

    private static List<BlockPos> applyBatchThreePhase(
            WorldServer world,
            List<ChunkSnapshotEntry> batch,
            List<Chunk> outModifiedChunks,
            boolean notifyChunkBorders) {
        List<BlockPos> notifyPositions = new ArrayList<BlockPos>();
        if (batch.isEmpty()) {
            return notifyPositions;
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

            List<TileEntity> oldTileEntities = new ArrayList<TileEntity>(liveChunk.getTileEntityMap().values());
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
            liveChunk.getTileEntityMap().clear();

            ClassInheritanceMultiMap<Entity>[] liveEntityLists = liveChunk.getEntityLists();
            for (int slice = 0; slice < liveEntityLists.length; slice++) {
                List<Entity> sliceList = new ArrayList<Entity>(liveEntityLists[slice]);
                for (Entity ent : sliceList) {
                    if (!(ent instanceof EntityPlayer)) {
                        try {
                            if (ent.isBeingRidden()) {
                                ent.removePassengers();
                            }
                            if (ent.isRiding()) {
                                ent.dismountRidingEntity();
                            }
                            // Immediately clears entitiesByUuid so same-UUID archived entities can spawn
                            world.removeEntityDangerously(ent);
                        } catch (Throwable t) {
                            EasyRollbackMod.LOGGER.warn("Failed to remove old entity during hot rollback", t);
                        }
                    }
                }
            }

            try {
                world.getPendingBlockUpdates(liveChunk, true);
            } catch (Throwable ignored) {
            }
        }

        if (!removedTes.isEmpty()) {
            world.loadedTileEntityList.removeAll(removedTes);
            world.tickableTileEntities.removeAll(removedTes);
            purgePrivateTileEntityQueues(world, removedTes);
        }

        // ==================== PHASE 2: GLOBAL BLOCK & LIGHT WRITE ====================
        for (ChunkSnapshotEntry entry : batch) {
            Chunk liveChunk = entry.liveChunk;
            Chunk archivedChunk = entry.decodedBlocksChunk;
            NBTTagCompound levelTag = entry.levelTag;

            ExtendedBlockStorage[] archivedStorage = archivedChunk.getBlockStorageArray();
            ExtendedBlockStorage[] copiedStorage = new ExtendedBlockStorage[archivedStorage.length];
            System.arraycopy(archivedStorage, 0, copiedStorage, 0, archivedStorage.length);
            liveChunk.setStorageArrays(copiedStorage);

            byte[] archivedBiomes = archivedChunk.getBiomeArray();
            if (archivedBiomes != null) {
                liveChunk.setBiomeArray(archivedBiomes.clone());
            }

            int[] archivedHeightMap = archivedChunk.getHeightMap();
            int[] liveHeightMap = liveChunk.getHeightMap();
            if (archivedHeightMap != null && liveHeightMap != null) {
                System.arraycopy(
                        archivedHeightMap,
                        0,
                        liveHeightMap,
                        0,
                        Math.min(archivedHeightMap.length, liveHeightMap.length));
            }
            liveChunk.setTerrainPopulated(archivedChunk.isTerrainPopulated());
            liveChunk.setLightPopulated(archivedChunk.isLightPopulated());
            liveChunk.setInhabitedTime(archivedChunk.getInhabitedTime());

            if (liveChunk.getCapabilities() != null
                    && levelTag != null
                    && levelTag.hasKey("ForgeCaps", Constants.NBT.TAG_COMPOUND)) {
                try {
                    liveChunk.getCapabilities().deserializeNBT(levelTag.getCompoundTag("ForgeCaps"));
                } catch (Throwable t) {
                    EasyRollbackMod.LOGGER.warn("Failed to restore 1.12.2 chunk ForgeCaps", t);
                }
            }

            liveChunk.generateSkylightMap();
        }

        // ==================== PHASE 3: GLOBAL TE, ENTITY, TILETICK & LOAD ====================
        List<BlockPos> redstonePositions = new ArrayList<BlockPos>();
        for (ChunkSnapshotEntry entry : batch) {
            Chunk liveChunk = entry.liveChunk;
            NBTTagCompound levelTag = entry.levelTag;

            if (levelTag != null) {
                NBTTagList teList = levelTag.getTagList("TileEntities", Constants.NBT.TAG_COMPOUND);
                for (int i = 0; i < teList.tagCount(); i++) {
                    NBTTagCompound teTag = teList.getCompoundTagAt(i);
                    try {
                        TileEntity te = TileEntity.create(world, teTag);
                        if (te != null) {
                            liveChunk.addTileEntity(te);
                            notifyPositions.add(te.getPos().toImmutable());
                        }
                    } catch (Throwable t) {
                        EasyRollbackMod.LOGGER.warn("Failed to restore 1.12.2 TileEntity", t);
                    }
                }

                NBTTagList entList = levelTag.getTagList("Entities", Constants.NBT.TAG_COMPOUND);
                for (int i = 0; i < entList.tagCount(); i++) {
                    NBTTagCompound entTag = entList.getCompoundTagAt(i);
                    try {
                        spawnArchivedEntityWithPassengers(world, entTag);
                    } catch (Throwable t) {
                        EasyRollbackMod.LOGGER.warn("Failed to respawn archived 1.12.2 entity", t);
                    }
                }

                if (levelTag.hasKey("TileTicks", Constants.NBT.TAG_LIST)) {
                    NBTTagList tickList = levelTag.getTagList("TileTicks", Constants.NBT.TAG_COMPOUND);
                    for (int i = 0; i < tickList.tagCount(); i++) {
                        NBTTagCompound tickTag = tickList.getCompoundTagAt(i);
                        Block block = tickTag.hasKey("i", Constants.NBT.TAG_STRING)
                                ? Block.getBlockFromName(tickTag.getString("i"))
                                : Block.getBlockById(tickTag.getInteger("i"));
                        if (block != null) {
                            world.scheduleBlockUpdate(
                                    new BlockPos(tickTag.getInteger("x"), tickTag.getInteger("y"), tickTag.getInteger("z")),
                                    block,
                                    tickTag.getInteger("t"),
                                    tickTag.getInteger("p"));
                        }
                    }
                }
            }

            collectPowerAndBorderPositions(liveChunk, redstonePositions, notifyChunkBorders);
            liveChunk.markDirty();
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

    private static Entity spawnArchivedEntityWithPassengers(WorldServer world, NBTTagCompound entTag) {
        Entity entity = EntityList.createEntityFromNBT(entTag, world);
        if (entity == null || entity instanceof EntityPlayer) {
            return null;
        }
        entity.isDead = false;
        if (!world.spawnEntity(entity)) {
            return null;
        }
        if (entTag.hasKey("Passengers", Constants.NBT.TAG_LIST)) {
            NBTTagList passengers = entTag.getTagList("Passengers", Constants.NBT.TAG_COMPOUND);
            for (int i = 0; i < passengers.tagCount(); i++) {
                Entity passenger = spawnArchivedEntityWithPassengers(world, passengers.getCompoundTagAt(i));
                if (passenger != null) {
                    passenger.startRiding(entity, true);
                }
            }
        }
        return entity;
    }

    @SuppressWarnings("rawtypes")
    private static void purgePrivateTileEntityQueues(WorldServer world, Set<TileEntity> removedTes) {
        for (Field f : World.class.getDeclaredFields()) {
            if (List.class.isAssignableFrom(f.getType())) {
                String name = f.getName();
                if ("addedTileEntityList".equals(name)
                        || "field_147484_a".equals(name)
                        || "tileEntitiesToBeRemoved".equals(name)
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

    private static void collectPowerAndBorderPositions(
            Chunk chunk,
            List<BlockPos> outPositions,
            boolean includePerimeter) {
        int baseX = chunk.x << 4;
        int baseZ = chunk.z << 4;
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
                        IBlockState state = sec.get(lx, ly, lz);
                        boolean isBorder = includePerimeter && (lx == 0 || lx == 15 || lz == 0 || lz == 15);
                        if (state.canProvidePower() || (isBorder && state.getBlock().hasTileEntity(state))) {
                            outPositions.add(new BlockPos(baseX + lx, baseY + ly, baseZ + lz));
                        }
                    }
                }
            }
        }
    }

    private static void fireNeighborUpdates(WorldServer world, List<BlockPos> positions) {
        for (int i = 0; i < positions.size(); i++) {
            BlockPos pos = positions.get(i);
            try {
                if (world.isBlockLoaded(pos)) {
                    Block block = world.getBlockState(pos).getBlock();
                    world.notifyNeighborsOfStateChange(pos, block, false);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void schedulePostRollbackGridRefresh(final WorldServer world, final List<BlockPos> tePositions) {
        if (tePositions == null || tePositions.isEmpty()) {
            return;
        }
        final List<BlockPos> snapshotPositions = new ArrayList<BlockPos>(tePositions);

        PendingRollbackScheduler.INSTANCE.scheduleFollowUp(2, new Runnable() {
            @Override
            public void run() {
                fireNeighborUpdates(world, snapshotPositions);
                for (int i = 0; i < snapshotPositions.size(); i++) {
                    BlockPos pos = snapshotPositions.get(i);
                    if (world.isBlockLoaded(pos)) {
                        IBlockState state = world.getBlockState(pos);
                        world.notifyBlockUpdate(pos, state, state, 3);
                    }
                }
            }
        });

        PendingRollbackScheduler.INSTANCE.scheduleFollowUp(10, new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < snapshotPositions.size(); i++) {
                    BlockPos pos = snapshotPositions.get(i);
                    if (!world.isBlockLoaded(pos)) {
                        continue;
                    }
                    IBlockState state = world.getBlockState(pos);
                    world.notifyBlockUpdate(pos, state, state, 3);
                    TileEntity te = world.getTileEntity(pos);
                    if (te != null) {
                        try {
                            Packet<?> pkt = te.getUpdatePacket();
                            if (pkt != null) {
                                int cx = pos.getX() >> 4;
                                int cz = pos.getZ() >> 4;
                                for (Object pObj : world.playerEntities) {
                                    if (pObj instanceof EntityPlayerMP) {
                                        EntityPlayerMP p = (EntityPlayerMP) pObj;
                                        if (world.getPlayerChunkMap().isPlayerWatchingChunk(p, cx, cz)) {
                                            p.connection.sendPacket(pkt);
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

    private static List<ChunkPos> collectLoadedCoords(WorldServer world) {
        List<ChunkPos> coords = new ArrayList<ChunkPos>();
        for (Chunk c : world.getChunkProvider().getLoadedChunks()) {
            coords.add(new ChunkPos(c.x, c.z));
        }
        return coords;
    }

    private static void pinChunksWithTickets(
            WorldServer world,
            List<ChunkPos> coords,
            List<ForgeChunkManager.Ticket> outTickets) {
        ForgeChunkManager.Ticket currentTicket = null;
        int usedInTicket = 0;
        int maxDepth = 200;

        for (ChunkPos coord : coords) {
            if (currentTicket == null || usedInTicket >= maxDepth) {
                currentTicket = ForgeChunkManager.requestTicket(
                        EasyRollbackMod.instance, world, ForgeChunkManager.Type.NORMAL);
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

    private static void syncModifiedChunksToPlayers(WorldServer world, List<Chunk> modifiedChunks) {
        if (modifiedChunks.isEmpty()) {
            return;
        }

        Set<Long> modifiedKeys = new HashSet<Long>(modifiedChunks.size());
        for (Chunk c : modifiedChunks) {
            modifiedKeys.add(Long.valueOf(ChunkPos.asLong(c.x, c.z)));
        }

        for (Object pObj : world.playerEntities) {
            if (!(pObj instanceof EntityPlayerMP)) {
                continue;
            }
            EntityPlayerMP player = (EntityPlayerMP) pObj;

            for (Chunk c : modifiedChunks) {
                if (world.getPlayerChunkMap().isPlayerWatchingChunk(player, c.x, c.z)) {
                    player.connection.sendPacket(new SPacketChunkData(c, 65535));
                    for (TileEntity te : c.getTileEntityMap().values()) {
                        try {
                            Packet<?> desc = te.getUpdatePacket();
                            if (desc != null) {
                                player.connection.sendPacket(desc);
                            }
                        } catch (Throwable t) {
                            EasyRollbackMod.LOGGER.warn("Failed to send TileEntity update packet", t);
                        }
                    }
                }
            }

            int pChunkX = MathHelper.floor(player.posX) >> 4;
            int pChunkZ = MathHelper.floor(player.posZ) >> 4;
            if (modifiedKeys.contains(Long.valueOf(ChunkPos.asLong(pChunkX, pChunkZ)))) {
                int bx = MathHelper.floor(player.posX);
                int by = MathHelper.floor(player.posY);
                int bz = MathHelper.floor(player.posZ);
                boolean insideSolid = world.getBlockState(new BlockPos(bx, by, bz)).getMaterial().isSolid()
                        || world.getBlockState(new BlockPos(bx, by + 1, bz)).getMaterial().isSolid();
                boolean overVoid = by < 1 || !world.getBlockState(new BlockPos(bx, by - 1, bz)).getMaterial().isSolid();
                if (insideSolid || overVoid) {
                    int safeY = world.getTopSolidOrLiquidBlock(new BlockPos(bx, 0, bz)).getY() + 1;
                    player.connection.setPlayerLocation(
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
