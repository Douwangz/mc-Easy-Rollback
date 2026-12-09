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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S21PacketChunkData;
import net.minecraft.network.play.server.S26PacketMapChunkBulk;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.MathHelper;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.AnvilChunkLoader;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.ChunkEvent;

/**
 * Forge 1.7.10 hot-rollback engine (Fallback Edition).
 *
 * <p>Workflow per dimension:
 * <ol>
 *   <li>Freeze block edits via {@link ChunkFreezeGuard} and pin target chunks with temporary
 *       {@link ForgeChunkManager.Ticket}s so they cannot unload mid-operation.</li>
 *   <li>Flush dirty chunks to disk and release Windows {@code RegionFileCache} handles.</li>
 *   <li>For full-dimension rollback, atomically replace {@code .mca} files on disk so
 *       unloaded chunks are also restored.</li>
 *   <li>Hot-apply archived {@link Chunk} data (blocks, skylight, biomes, all modded
 *       {@link TileEntity} and non-player {@link Entity} NBT) onto live loaded chunks.</li>
 *   <li>Resend chunks to watching players via {@link S26PacketMapChunkBulk} /
 *       {@link S21PacketChunkData} + {@link TileEntity#getDescriptionPacket()}, and
 *       safely adjust player Y position if suffocating or over void.</li>
 * </ol>
 *
 * <p><strong>Compatibility Disclaimer:</strong> Assumes single-threaded main server tick
 * execution. Multithreaded tick or async chunk-loading mods may conflict with region
 * handle release and live chunk replacement.
 */
public final class Forge1710HotRollbackEngine {

    private static final int MAX_BULK_CHUNKS = 5;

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
                        // Rollback tickets are strictly temporary and released in finally;
                        // if a crash left stale tickets behind, release them cleanly.
                        for (ForgeChunkManager.Ticket ticket : tickets) {
                            ForgeChunkManager.releaseTicket(ticket);
                        }
                    }
                });
    }

    @SuppressWarnings("unchecked")
    public RollbackResult rollbackDimension(
            WorldServer world,
            File archiveRoot,
            int archiveDimId,
            String backupId) {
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

            // 4. Hot-apply archived chunk data onto live loaded chunks
            for (ChunkCoordIntPair coord : targetCoords) {
                if (!world.theChunkProviderServer.chunkExists(coord.chunkXPos, coord.chunkZPos)) {
                    continue;
                }
                Chunk liveChunk = world.theChunkProviderServer.provideChunk(coord.chunkXPos, coord.chunkZPos);
                String mcaName = RollbackAreaCalculator.getMcaFileName(coord.chunkXPos, coord.chunkZPos);
                File archivedMca = layout.resolveArchivedMcaFile(archiveRoot, archiveDimId, backupId, mcaName);
                if (!archivedMca.isFile()) {
                    continue;
                }

                // AnvilChunkLoader expects the parent directory of "region/".
                File snapshotDimDir = archivedMca.getParentFile().getParentFile();
                AnvilChunkLoader loader = new AnvilChunkLoader(snapshotDimDir);
                Chunk archivedChunk = loader.loadChunk(world, coord.chunkXPos, coord.chunkZPos);
                if (archivedChunk != null) {
                    applyArchivedChunkToLive(world, liveChunk, archivedChunk);
                    modifiedChunks.add(liveChunk);
                }
            }

            // Release any RegionFileCache handles opened by AnvilChunkLoader on snapshot dirs.
            Forge1710WorldStorageHelper.releaseRegionFileLocks();

            // 5. Resend modified chunks & TileEntity packets to watching players + anti-suffocation check
            syncModifiedChunksToPlayers(world, modifiedChunks);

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
            for (ChunkCoordIntPair coord : targetCoords) {
                Chunk liveChunk = world.theChunkProviderServer.provideChunk(coord.chunkXPos, coord.chunkZPos);
                Chunk archivedChunk = loader.loadChunk(world, coord.chunkXPos, coord.chunkZPos);
                if (archivedChunk != null && liveChunk != null) {
                    applyArchivedChunkToLive(world, liveChunk, archivedChunk);
                    modifiedChunks.add(liveChunk);
                }
            }

            Forge1710WorldStorageHelper.flushWorldToDisk(world);
            Forge1710WorldStorageHelper.releaseRegionFileLocks();
            syncModifiedChunksToPlayers(world, modifiedChunks);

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
    private static void applyArchivedChunkToLive(WorldServer world, Chunk liveChunk, Chunk archivedChunk) {
        // Notify third-party mods (IC2 EnergyNet, AE2 ME Grid, Thaumcraft, EnderIO) to detach old nodes cleanly.
        try {
            MinecraftForge.EVENT_BUS.post(new ChunkEvent.Unload(liveChunk));
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("Mod ChunkEvent.Unload listener threw during hot rollback", t);
        }

        // 1. Invalidate and remove old TileEntities from world & liveChunk
        List<TileEntity> oldTileEntities = new ArrayList<TileEntity>(liveChunk.chunkTileEntityMap.values());
        for (TileEntity oldTe : oldTileEntities) {
            try {
                oldTe.onChunkUnload();
                oldTe.invalidate();
                world.loadedTileEntityList.remove(oldTe);
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.warn("Failed to unload old TileEntity cleanly", t);
            }
        }
        liveChunk.chunkTileEntityMap.clear();

        // 2. Remove old non-player entities from liveChunk
        for (int slice = 0; slice < liveChunk.entityLists.length; slice++) {
            List<Entity> sliceList = new ArrayList<Entity>(liveChunk.entityLists[slice]);
            for (Entity ent : sliceList) {
                if (!(ent instanceof EntityPlayer)) {
                    try {
                        world.removeEntity(ent);
                    } catch (Throwable t) {
                        EasyRollbackMod.LOGGER.warn("Failed to remove old entity during hot rollback", t);
                    }
                }
            }
        }

        // 3. Copy block storage, biome array, height maps, and population flags
        ExtendedBlockStorage[] archivedStorage = archivedChunk.getBlockStorageArray();
        ExtendedBlockStorage[] copiedStorage = new ExtendedBlockStorage[archivedStorage.length];
        System.arraycopy(archivedStorage, 0, copiedStorage, 0, archivedStorage.length);
        liveChunk.setStorageArrays(copiedStorage);

        byte[] archivedBiomes = archivedChunk.getBiomeArray();
        if (archivedBiomes != null) {
            liveChunk.setBiomeArray(archivedBiomes.clone());
        }

        System.arraycopy(archivedChunk.heightMap, 0, liveChunk.heightMap, 0, liveChunk.heightMap.length);
        System.arraycopy(
                archivedChunk.precipitationHeightMap,
                0,
                liveChunk.precipitationHeightMap,
                0,
                liveChunk.precipitationHeightMap.length);
        liveChunk.isTerrainPopulated = archivedChunk.isTerrainPopulated;
        liveChunk.isLightPopulated = archivedChunk.isLightPopulated;

        // 4. Re-attach archived TileEntities (preserving 100% of third-party mod NBT)
        for (Object obj : archivedChunk.chunkTileEntityMap.entrySet()) {
            Map.Entry<ChunkPosition, TileEntity> entry = (Map.Entry<ChunkPosition, TileEntity>) obj;
            ChunkPosition pos = entry.getKey();
            TileEntity te = entry.getValue();
            if (te != null) {
                try {
                    te.setWorldObj(world);
                    te.validate();
                    liveChunk.func_150812_a(pos.chunkPosX, pos.chunkPosY, pos.chunkPosZ, te);
                    world.addTileEntity(te);
                } catch (Throwable t) {
                    EasyRollbackMod.LOGGER.warn("Failed to restore TileEntity at " + pos, t);
                }
            }
        }

        // 5. Re-spawn archived non-player entities
        for (int slice = 0; slice < archivedChunk.entityLists.length; slice++) {
            List<Entity> archivedEnts = archivedChunk.entityLists[slice];
            for (Entity ent : archivedEnts) {
                if (!(ent instanceof EntityPlayer)) {
                    try {
                        ent.worldObj = world;
                        ent.isDead = false;
                        world.spawnEntityInWorld(ent);
                    } catch (Throwable t) {
                        EasyRollbackMod.LOGGER.warn("Failed to respawn archived entity", t);
                    }
                }
            }
        }

        liveChunk.generateSkylightMap();
        liveChunk.setChunkModified();

        // Notify third-party mods to re-register restored TileEntity/grid nodes.
        try {
            MinecraftForge.EVENT_BUS.post(new ChunkEvent.Load(liveChunk));
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("Mod ChunkEvent.Load listener threw during hot rollback", t);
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

            // Send in batches of up to MAX_BULK_CHUNKS
            for (int i = 0; i < watched.size(); i += MAX_BULK_CHUNKS) {
                int end = Math.min(watched.size(), i + MAX_BULK_CHUNKS);
                List<Chunk> batch = watched.subList(i, end);
                if (batch.size() == 1) {
                    player.playerNetServerHandler.sendPacket(new S21PacketChunkData(batch.get(0), true, 65535));
                } else {
                    player.playerNetServerHandler.sendPacket(new S26PacketMapChunkBulk(batch));
                }

                // Follow immediately with TileEntity description packets so signs/machines sync visually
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

            // Safety check: if player stands in a rolled-back chunk and is suffocating or over air, move to safe top Y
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
