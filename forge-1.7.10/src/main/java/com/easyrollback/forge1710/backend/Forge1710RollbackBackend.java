package com.easyrollback.forge1710.backend;

import com.easyrollback.core.api.IRollbackBackend;
import com.easyrollback.core.backup.McaBackupEngine;
import com.easyrollback.core.backup.OffsiteArchiveService;
import com.easyrollback.core.backup.PartialChunkBackupEngine;
import com.easyrollback.core.backup.WholeWorldBackupEngine;
import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.config.StorageAndOffsiteConfig;
import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.index.BackupIndexManager;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.RollbackRequest;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.core.retention.RetentionPolicy;
import com.easyrollback.forge1710.EasyRollbackMod;
import com.easyrollback.forge1710.backup.Forge1710WorldStorageHelper;
import com.easyrollback.forge1710.config.EasyRollbackConfig;
import com.easyrollback.forge1710.data.RollbackIndexData;
import com.easyrollback.forge1710.rollback.Forge1710HotRollbackEngine;
import com.easyrollback.forge1710.rollback.Forge1710PlayerStateManager;
import com.easyrollback.forge1710.rollback.ModDataHotReloadBridge;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

/**
 * Forge 1.7.10 implementation of {@link IRollbackBackend}.
 *
 * <p>Manages whole-world differential backups (all loaded dimensions' MCA regions,
 * {@code level.dat}, {@code playerdata/}, and online player inventories/states)
 * indexed in Overworld's {@link RollbackIndexData}.
 */
public class Forge1710RollbackBackend implements IRollbackBackend {

    private final BackupIndexManager indexManager = new BackupIndexManager();
    private final McaBackupEngine backupEngine = new McaBackupEngine();
    private final WholeWorldBackupEngine wholeWorldEngine = new WholeWorldBackupEngine();
    private final PartialChunkBackupEngine partialEngine = new PartialChunkBackupEngine();
    private final RetentionPolicy retentionPolicy = new RetentionPolicy();
    private final Forge1710HotRollbackEngine hotRollbackEngine = new Forge1710HotRollbackEngine(backupEngine);

    @Override
    public int getSupportedFormatVersion() {
        return BackupMetadata.CURRENT_FORMAT_VERSION;
    }

    public void syncFromWorld(WorldServer world, RollbackIndexData data) {
        if (world == null || data == null || world.provider.dimensionId != 0) {
            return;
        }
        indexManager.replaceDimensionBackups(BackupMetadata.WHOLE_WORLD_DIM_ID, data.getBackups());

        // Crash recovery: reconcile any committed snapshots on disk that weren't yet flushed to easyrollback_index.dat
        if (!data.isReadOnlyFutureFormat()) {
            File backupRoot = Forge1710WorldStorageHelper.getBackupRootDir(world);
            List<BackupMetadata> onDisk = new ArrayList<BackupMetadata>(wholeWorldEngine.scanCommittedSnapshots(backupRoot));
            onDisk.addAll(partialEngine.scanCommittedSnapshots(backupRoot));
            boolean recovered = false;
            for (BackupMetadata diskMeta : onDisk) {
                if (indexManager.findById(BackupMetadata.WHOLE_WORLD_DIM_ID, diskMeta.getBackupId()) == null) {
                    data.addBackup(diskMeta);
                    indexManager.addBackup(diskMeta);
                    recovered = true;
                }
            }
            if (recovered) {
                world.perWorldStorage.saveAllData();
                EasyRollbackMod.LOGGER.info("Recovered committed backup index entries from disk after unexpected shutdown.");
            }
        }
    }

    @Override
    public List<BackupMetadata> listBackups(int dimensionId) {
        WorldServer overworld = DimensionManager.getWorld(0);
        if (overworld != null) {
            RollbackIndexData data = RollbackIndexData.getOrCreate(overworld);
            syncFromWorld(overworld, data);
        }
        return indexManager.getBackupsForDimension(BackupMetadata.WHOLE_WORLD_DIM_ID);
    }

    @Override
    public List<BackupMetadata> listAllBackups() {
        return listBackups(BackupMetadata.WHOLE_WORLD_DIM_ID);
    }

    @Override
    public BackupMetadata createManualBackup(int dimensionId, String note) {
        return createWholeWorldBackupInternal(note, false);
    }

    @Override
    public BackupMetadata createPartialChunkBackup(
            int dimensionId,
            int minChunkX,
            int maxChunkX,
            int minChunkZ,
            int maxChunkZ,
            String note) {
        WorldServer overworld = DimensionManager.getWorld(0);
        WorldServer targetWorld = DimensionManager.getWorld(dimensionId);
        if (overworld == null || targetWorld == null) {
            EasyRollbackMod.LOGGER.warn("Cannot create partial-chunk backup: dim {} or Overworld not loaded", Integer.valueOf(dimensionId));
            return null;
        }
        RollbackIndexData indexData = RollbackIndexData.getOrCreate(overworld);
        if (indexData.isReadOnlyFutureFormat()) {
            return null;
        }

        try {
            Forge1710WorldStorageHelper.flushWorldToDisk(targetWorld);
            File backupRoot = Forge1710WorldStorageHelper.getBackupRootDir(overworld);
            File regionDir = Forge1710WorldStorageHelper.getDimensionRegionDir(targetWorld);
            String effectiveNote = (note != null && !note.trim().isEmpty())
                    ? note.trim()
                    : BackupMetadata.formatTimestamp(System.currentTimeMillis());

            BackupMetadata metadata = partialEngine.createPartialBackup(
                    backupRoot,
                    dimensionId,
                    regionDir,
                    minChunkX,
                    maxChunkX,
                    minChunkZ,
                    maxChunkZ,
                    effectiveNote);

            indexData.addBackup(metadata);
            indexManager.addBackup(metadata);
            overworld.perWorldStorage.saveAllData();
            return metadata;
        } catch (Exception e) {
            EasyRollbackMod.LOGGER.error("Failed to create partial-chunk backup in dim " + dimensionId, e);
            return null;
        }
    }

    @Override
    public BackupMetadata createAutoBackup(int dimensionId, String note) {
        BackupMetadata created = createWholeWorldBackupInternal(note, true);
        if (created != null) {
            WorldServer overworld = DimensionManager.getWorld(0);
            if (overworld != null) {
                pruneWholeWorldBackups(overworld);
            }
        }
        return created;
    }

    public void runAutoBackupForLoadedWorlds() {
        AutoBackupConfig config = EasyRollbackConfig.get();
        WorldServer[] worlds = DimensionManager.getWorlds();
        if (worlds == null || worlds.length == 0) {
            return;
        }

        if (config.isBackupOnlyWhenPlayersOnline()) {
            boolean anyOnline = false;
            for (WorldServer world : worlds) {
                if (world != null && !world.playerEntities.isEmpty()) {
                    anyOnline = true;
                    break;
                }
            }
            if (!anyOnline) {
                return;
            }
        }
        createAutoBackup(BackupMetadata.WHOLE_WORLD_DIM_ID, "");
    }

    public int pruneWholeWorldBackups(WorldServer overworld) {
        return pruneWholeWorldBackups(overworld, null);
    }

    public int pruneWholeWorldBackups(WorldServer overworld, String protectedBackupId) {
        if (overworld == null) {
            return 0;
        }
        RollbackIndexData indexData = RollbackIndexData.getOrCreate(overworld);
        if (indexData.isReadOnlyFutureFormat()) {
            return 0;
        }

        syncFromWorld(overworld, indexData);
        List<BackupMetadata> current = indexManager.getBackupsForDimension(BackupMetadata.WHOLE_WORLD_DIM_ID);
        List<BackupMetadata> toDelete = retentionPolicy.selectBackupsToDelete(
                current, EasyRollbackConfig.get(), protectedBackupId);
        if (toDelete.isEmpty()) {
            return 0;
        }

        File backupRoot = Forge1710WorldStorageHelper.getBackupRootDir(overworld);
        List<Integer> knownDims = collectKnownDimensionIds(backupRoot);

        int deletedCount = 0;
        for (BackupMetadata victim : toDelete) {
            List<BackupMetadata> latest = indexManager.getBackupsForDimension(BackupMetadata.WHOLE_WORLD_DIM_ID);
            List<String> remainingOldestFirst = new ArrayList<String>();
            for (int i = latest.size() - 1; i >= 0; i--) {
                String id = latest.get(i).getBackupId();
                if (!victim.getBackupId().equals(id)) {
                    remainingOldestFirst.add(id);
                }
            }
            try {
                wholeWorldEngine.deleteWholeWorldSnapshot(
                        backupRoot,
                        victim.getBackupId(),
                        remainingOldestFirst,
                        knownDims);
                indexData.removeBackup(victim.getBackupId());
                indexManager.removeBackup(BackupMetadata.WHOLE_WORLD_DIM_ID, victim.getBackupId());
                deletedCount++;
            } catch (Exception e) {
                EasyRollbackMod.LOGGER.error(
                        "Failed to prune whole-world backup " + victim.getBackupId(),
                        e);
            }
        }
        if (deletedCount > 0) {
            overworld.perWorldStorage.saveAllData();
        }
        return deletedCount;
    }

    private List<Integer> collectKnownDimensionIds(File backupRoot) {
        java.util.Set<Integer> dims = new java.util.LinkedHashSet<Integer>();
        WorldServer[] loaded = DimensionManager.getWorlds();
        if (loaded != null) {
            for (WorldServer w : loaded) {
                if (w != null) {
                    dims.add(Integer.valueOf(w.provider.dimensionId));
                }
            }
        }
        File wholeWorldRoot = wholeWorldEngine.getWholeWorldRoot(backupRoot);
        File[] children = wholeWorldRoot.listFiles();
        if (children != null) {
            for (File child : children) {
                if (child.isDirectory() && child.getName().startsWith("dim_")) {
                    try {
                        dims.add(Integer.valueOf(Integer.parseInt(child.getName().substring(4))));
                    } catch (NumberFormatException ignored) {
                        // Ignore unrelated folder names.
                    }
                }
            }
        }
        return new ArrayList<Integer>(dims);
    }

    @Override
    public RollbackResult deleteBackup(String backupId) {
        if (backupId == null || backupId.trim().isEmpty()) {
            return RollbackResult.fail(LangText.of("easyrollback.err.invalid_backup_id"));
        }
        WorldServer overworld = DimensionManager.getWorld(0);
        if (overworld == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.overworld_not_loaded"));
        }
        RollbackIndexData indexData = RollbackIndexData.getOrCreate(overworld);
        if (indexData.isReadOnlyFutureFormat()) {
            return RollbackResult.fail(LangText.of("easyrollback.err.read_only_format"));
        }

        syncFromWorld(overworld, indexData);
        BackupMetadata target = indexManager.findById(BackupMetadata.WHOLE_WORLD_DIM_ID, backupId);
        if (target == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.backup_not_found"));
        }

        List<BackupMetadata> all = indexManager.getBackupsForDimension(BackupMetadata.WHOLE_WORLD_DIM_ID);
        List<String> remainingOldestFirst = new ArrayList<String>();
        for (int i = all.size() - 1; i >= 0; i--) {
            String id = all.get(i).getBackupId();
            if (!backupId.equals(id)) {
                remainingOldestFirst.add(id);
            }
        }

        File backupRoot = Forge1710WorldStorageHelper.getBackupRootDir(overworld);
        List<Integer> knownDims = collectKnownDimensionIds(backupRoot);
        try {
            if (target.isPartialChunks()) {
                partialEngine.deleteSnapshot(backupRoot, backupId);
            } else {
                wholeWorldEngine.deleteWholeWorldSnapshot(backupRoot, backupId, remainingOldestFirst, knownDims);
            }
            indexData.removeBackup(backupId);
            indexManager.removeBackup(BackupMetadata.WHOLE_WORLD_DIM_ID, backupId);
            overworld.perWorldStorage.saveAllData();
            return RollbackResult.ok(LangText.of("easyrollback.ok.delete", target.getDisplayName()), 0);
        } catch (Exception e) {
            EasyRollbackMod.LOGGER.error("Failed to delete backup " + backupId, e);
            return RollbackResult.fail(LangText.of("easyrollback.err.delete_failed", e.getMessage()));
        }
    }

    @Override
    public RollbackResult deleteBackups(List<String> backupIds) {
        if (backupIds == null || backupIds.isEmpty()) {
            return RollbackResult.fail(LangText.of("easyrollback.err.batch_empty_selection"));
        }
        WorldServer overworld = DimensionManager.getWorld(0);
        if (overworld == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.overworld_not_loaded"));
        }
        RollbackIndexData indexData = RollbackIndexData.getOrCreate(overworld);
        if (indexData.isReadOnlyFutureFormat()) {
            return RollbackResult.fail(LangText.of("easyrollback.err.read_only_format"));
        }

        syncFromWorld(overworld, indexData);
        java.util.Set<String> toDeleteSet = new java.util.LinkedHashSet<String>();
        for (String id : backupIds) {
            if (id != null && !id.trim().isEmpty()
                    && indexManager.findById(BackupMetadata.WHOLE_WORLD_DIM_ID, id) != null) {
                toDeleteSet.add(id);
            }
        }
        if (toDeleteSet.isEmpty()) {
            return RollbackResult.fail(LangText.of("easyrollback.err.batch_none_found"));
        }

        List<BackupMetadata> all = indexManager.getBackupsForDimension(BackupMetadata.WHOLE_WORLD_DIM_ID);
        List<String> remainingOldestFirst = new ArrayList<String>();
        for (int i = all.size() - 1; i >= 0; i--) {
            String id = all.get(i).getBackupId();
            if (!toDeleteSet.contains(id)) {
                remainingOldestFirst.add(id);
            }
        }

        File backupRoot = Forge1710WorldStorageHelper.getBackupRootDir(overworld);
        List<Integer> knownDims = collectKnownDimensionIds(backupRoot);
        int deletedCount = 0;

        for (String id : toDeleteSet) {
            try {
                BackupMetadata meta = indexManager.findById(BackupMetadata.WHOLE_WORLD_DIM_ID, id);
                if (meta != null && meta.isPartialChunks()) {
                    partialEngine.deleteSnapshot(backupRoot, id);
                } else {
                    wholeWorldEngine.deleteWholeWorldSnapshot(backupRoot, id, remainingOldestFirst, knownDims);
                }
                indexData.removeBackup(id);
                indexManager.removeBackup(BackupMetadata.WHOLE_WORLD_DIM_ID, id);
                deletedCount++;
            } catch (Exception e) {
                EasyRollbackMod.LOGGER.error("Failed to batch-delete backup " + id, e);
            }
        }

        if (deletedCount == 0) {
            return RollbackResult.fail(LangText.of("easyrollback.err.batch_failed"));
        }
        overworld.perWorldStorage.saveAllData();
        return RollbackResult.ok(LangText.of("easyrollback.ok.batch_delete", Integer.valueOf(deletedCount)), 0);
    }

    private BackupMetadata createWholeWorldBackupInternal(String note, boolean autoBackup) {
        WorldServer overworld = DimensionManager.getWorld(0);
        if (overworld == null) {
            EasyRollbackMod.LOGGER.warn("Cannot create whole-world backup: Overworld (Dim 0) is not loaded");
            return null;
        }

        RollbackIndexData indexData = RollbackIndexData.getOrCreate(overworld);
        if (indexData.isReadOnlyFutureFormat()) {
            EasyRollbackMod.LOGGER.warn("Refusing to append whole-world backup due to read-only future index format");
            return null;
        }

        try {
            // Flush chunks and save playerdata before snapshotting
            WorldServer[] worlds = DimensionManager.getWorlds();
            Map<Integer, File> dimRegionDirs = new LinkedHashMap<Integer, File>();
            Map<Integer, List<int[]>> forcedByDim = new LinkedHashMap<Integer, List<int[]>>();
            if (worlds != null) {
                for (WorldServer w : worlds) {
                    if (w == null || w.getSaveHandler() == null) {
                        continue;
                    }
                    int dimId = w.provider.dimensionId;
                    if (EasyRollbackConfig.isDimensionBlacklisted(dimId)) {
                        continue;
                    }
                    File regionDir = Forge1710WorldStorageHelper.getDimensionRegionDir(w);
                    if (regionDir != null && regionDir.isDirectory()) {
                        Forge1710WorldStorageHelper.flushWorldToDisk(w);
                        dimRegionDirs.put(Integer.valueOf(dimId), regionDir);
                        List<int[]> forcedList = new ArrayList<int[]>();
                        for (ChunkCoordIntPair pair : w.getPersistentChunks().keySet()) {
                            forcedList.add(new int[] {pair.chunkXPos, pair.chunkZPos});
                        }
                        if (!forcedList.isEmpty()) {
                            forcedByDim.put(Integer.valueOf(dimId), forcedList);
                        }
                    }
                }
            }

            syncFromWorld(overworld, indexData);
            List<BackupMetadata> existing = indexManager.getBackupsForDimension(BackupMetadata.WHOLE_WORLD_DIM_ID);
            String latestBackupId = existing.isEmpty() ? null : existing.get(0).getBackupId();

            File backupRoot = Forge1710WorldStorageHelper.getBackupRootDir(overworld);
            File worldRootDir = Forge1710WorldStorageHelper.getWorldRootDir(overworld);
            StorageAndOffsiteConfig storageCfg = EasyRollbackConfig.getStorageAndOffsite();

            if (!ensureSufficientDiskSpace(overworld, indexData, backupRoot, storageCfg, autoBackup)) {
                return null;
            }
            existing = indexManager.getBackupsForDimension(BackupMetadata.WHOLE_WORLD_DIM_ID);
            latestBackupId = existing.isEmpty() ? null : existing.get(0).getBackupId();

            String effectiveNote = (note != null && !note.trim().isEmpty())
                    ? note.trim()
                    : BackupMetadata.formatTimestamp(System.currentTimeMillis());

            // Flush world-scoped mod progression (Better Questing, HQM, WorldSavedData) before snapshotting
            ModDataHotReloadBridge.flushBeforeBackup(MinecraftServer.getServer(), overworld);

            BackupMetadata metadata = wholeWorldEngine.createWholeWorldBackup(
                    backupRoot,
                    worldRootDir,
                    dimRegionDirs,
                    latestBackupId,
                    effectiveNote,
                    autoBackup,
                    storageCfg);

            // Capture full live NBT of all online players (inventory, armor, ender chest, XP, health, mod NBT)
            Forge1710PlayerStateManager.captureOnlinePlayers(
                    wholeWorldEngine.getOnlinePlayersDir(backupRoot, metadata.getBackupId()));
            wholeWorldEngine.writeForcedChunks(
                    wholeWorldEngine.getMetaSnapshotDir(backupRoot, metadata.getBackupId()),
                    forcedByDim);

            indexData.addBackup(metadata);
            indexManager.addBackup(metadata);
            overworld.perWorldStorage.saveAllData();
            EasyRollbackMod.LOGGER.info(
                    "Created {} whole-world backup {} ({} changed MCA files, {} bytes, compressed={})",
                    autoBackup ? "auto" : "manual",
                    metadata.getBackupId(),
                    Integer.valueOf(metadata.getCoveredMcaFiles().size()),
                    Long.valueOf(metadata.getSizeBytes()),
                    Boolean.valueOf(storageCfg.isCompressSnapshots()));

            OffsiteArchiveService.submitWholeWorldArchiveIfTriggered(
                    backupRoot,
                    worldRootDir != null ? worldRootDir.getName() : "world",
                    metadata,
                    dimRegionDirs.keySet(),
                    storageCfg,
                    new OffsiteArchiveService.StatusLogger() {
                        @Override
                        public void info(String message) {
                            EasyRollbackMod.LOGGER.info(message);
                        }

                        @Override
                        public void warn(String message) {
                            EasyRollbackMod.LOGGER.warn(message);
                        }
                    });
            return metadata;
        } catch (Exception e) {
            EasyRollbackMod.LOGGER.error("Failed to create whole-world backup", e);
            return null;
        }
    }

    private boolean ensureSufficientDiskSpace(
            WorldServer overworld,
            RollbackIndexData indexData,
            File backupRoot,
            StorageAndOffsiteConfig storageCfg,
            boolean autoBackup) {
        long minBytes = storageCfg.getMinFreeDiskSpaceBytes();
        if (minBytes <= 0L || backupRoot == null) {
            return true;
        }
        File probe = backupRoot.exists() ? backupRoot : backupRoot.getParentFile();
        if (probe == null || !probe.exists()) {
            return true;
        }
        if (probe.getUsableSpace() >= minBytes) {
            return true;
        }
        EasyRollbackMod.LOGGER.warn(
                "Low free disk space ({} MB < {} MB threshold); running emergency auto-backup cleanup.",
                Long.valueOf(probe.getUsableSpace() / (1024L * 1024L)),
                Integer.valueOf(storageCfg.getMinFreeDiskSpaceMB()));
        List<Integer> knownDims = collectKnownDimensionIds(backupRoot);
        AutoBackupConfig autoCfg = EasyRollbackConfig.get();
        boolean prunedAny = false;
        while (probe.getUsableSpace() < minBytes) {
            List<BackupMetadata> current = indexManager.getBackupsForDimension(BackupMetadata.WHOLE_WORLD_DIM_ID);
            BackupMetadata victim = retentionPolicy.selectOldestEmergencyBackup(current, autoCfg);
            if (victim == null) {
                break;
            }
            List<String> remainingOldestFirst = new ArrayList<String>();
            for (int i = current.size() - 1; i >= 0; i--) {
                String id = current.get(i).getBackupId();
                if (!victim.getBackupId().equals(id)) {
                    remainingOldestFirst.add(id);
                }
            }
            try {
                wholeWorldEngine.deleteWholeWorldSnapshot(backupRoot, victim.getBackupId(), remainingOldestFirst, knownDims);
                indexData.removeBackup(victim.getBackupId());
                indexManager.removeBackup(BackupMetadata.WHOLE_WORLD_DIM_ID, victim.getBackupId());
                prunedAny = true;
            } catch (Exception e) {
                EasyRollbackMod.LOGGER.error("Emergency disk cleanup failed for " + victim.getBackupId(), e);
                break;
            }
        }
        if (prunedAny) {
            overworld.perWorldStorage.saveAllData();
        }
        if (probe.getUsableSpace() < minBytes && autoBackup) {
            EasyRollbackMod.LOGGER.warn(
                    "Skipping automatic backup: free disk space ({} MB) is still below minFreeDiskSpaceMB ({} MB).",
                    Long.valueOf(probe.getUsableSpace() / (1024L * 1024L)),
                    Integer.valueOf(storageCfg.getMinFreeDiskSpaceMB()));
            return false;
        }
        return true;
    }

    @Override
    public RollbackResult renameBackup(int dimensionId, String backupId, String newName) {
        String trimmed = newName != null ? newName.trim() : "";
        if (trimmed.isEmpty()) {
            return RollbackResult.fail(LangText.of("easyrollback.err.empty_name"));
        }
        if (trimmed.length() > 48) {
            trimmed = trimmed.substring(0, 48);
        }

        WorldServer overworld = DimensionManager.getWorld(0);
        if (overworld == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.overworld_not_loaded"));
        }

        RollbackIndexData indexData = RollbackIndexData.getOrCreate(overworld);
        if (indexData.isReadOnlyFutureFormat()) {
            return RollbackResult.fail(LangText.of("easyrollback.err.read_only_format"));
        }

        BackupMetadata target = indexManager.findById(BackupMetadata.WHOLE_WORLD_DIM_ID, backupId);
        if (target == null) {
            syncFromWorld(overworld, indexData);
            target = indexManager.findById(BackupMetadata.WHOLE_WORLD_DIM_ID, backupId);
        }
        if (target == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.backup_not_found"));
        }
        if (target.isAutoBackup()) {
            return RollbackResult.fail(LangText.of("easyrollback.err.auto_backup_no_rename"));
        }

        BackupMetadata updated = indexData.renameBackup(backupId, trimmed);
        if (updated == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.rename_failed"));
        }
        indexManager.updateBackup(updated);
        overworld.perWorldStorage.saveAllData();

        try {
            File backupRoot = Forge1710WorldStorageHelper.getBackupRootDir(overworld);
            if (target.isPartialChunks()) {
                partialEngine.updateNote(backupRoot, backupId, trimmed);
            } else {
                wholeWorldEngine.updateWholeWorldNote(backupRoot, backupId, trimmed);
            }
        } catch (Exception e) {
            EasyRollbackMod.LOGGER.warn("Updated index but failed to update manifest note for " + backupId, e);
        }

        return RollbackResult.ok(LangText.of("easyrollback.ok.rename", trimmed), 0);
    }

    @Override
    public RollbackResult executeRollback(RollbackRequest request) {
        if (request == null || request.getBackupId().isEmpty()) {
            return RollbackResult.fail(LangText.of("easyrollback.err.invalid_request"));
        }

        WorldServer overworld = DimensionManager.getWorld(0);
        if (overworld == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.overworld_not_loaded"));
        }

        File backupRoot = Forge1710WorldStorageHelper.getBackupRootDir(overworld);
        BackupMetadata targetMeta = indexManager.findById(BackupMetadata.WHOLE_WORLD_DIM_ID, request.getBackupId());
        if (targetMeta != null && targetMeta.isPartialChunks()) {
            WorldServer targetWorld = DimensionManager.getWorld(targetMeta.getDimensionId());
            if (targetWorld == null) {
                return RollbackResult.fail(LangText.of("easyrollback.err.dim_not_loaded"));
            }
            BackupMetadata preRollbackSnap = createWholeWorldBackupInternal(
                    BackupMetadata.makePreRollbackNote(System.currentTimeMillis()), true);
            File snapshotDir = partialEngine.getSnapshotDir(backupRoot, targetMeta.getBackupId());
            RollbackResult partialRes = hotRollbackEngine.rollbackPartialChunks(
                    targetWorld,
                    snapshotDir,
                    targetMeta.getMinChunkX(),
                    targetMeta.getMaxChunkX(),
                    targetMeta.getMinChunkZ(),
                    targetMeta.getMaxChunkZ());
            if (partialRes.isSuccess() && preRollbackSnap != null) {
                pruneWholeWorldBackups(overworld, preRollbackSnap.getBackupId());
            }
            return partialRes;
        }

        // Capture a pre-rollback safety snapshot into Auto Backups so the user can undo this rollback anytime
        BackupMetadata preRollbackSnap = createWholeWorldBackupInternal(
                BackupMetadata.makePreRollbackNote(System.currentTimeMillis()), true);

        File wholeWorldRoot = wholeWorldEngine.getWholeWorldRoot(backupRoot);
        File worldRootDir = Forge1710WorldStorageHelper.getWorldRootDir(overworld);
        File metaSnapshotDir = wholeWorldEngine.getMetaSnapshotDir(backupRoot, request.getBackupId());

        int totalChunks = 0;
        WorldServer[] loadedWorlds = DimensionManager.getWorlds();
        if (loadedWorlds != null) {
            for (WorldServer world : loadedWorlds) {
                if (world == null) {
                    continue;
                }
                int targetDim = world.provider.dimensionId;
                if (EasyRollbackConfig.isDimensionBlacklisted(targetDim)) {
                    continue;
                }
                RollbackResult res = hotRollbackEngine.rollbackDimension(
                        world,
                        wholeWorldRoot,
                        targetDim,
                        request.getBackupId(),
                        wholeWorldEngine.readForcedChunks(metaSnapshotDir, targetDim));
                if (!res.isSuccess()) {
                    return res;
                }
                totalChunks += res.getAffectedChunks();
            }
        }

        int restoredPlayers = Forge1710PlayerStateManager.restoreAllPlayersAndWorldMeta(
                overworld,
                metaSnapshotDir,
                worldRootDir);

        wholeWorldEngine.restoreWorldExtraState(metaSnapshotDir, worldRootDir, EasyRollbackConfig.getStorageAndOffsite());
        ModDataHotReloadBridge.hotReloadAfterRollback(MinecraftServer.getServer(), overworld, worldRootDir);

        if (preRollbackSnap != null) {
            pruneWholeWorldBackups(overworld, preRollbackSnap.getBackupId());
        }

        return RollbackResult.ok(
                LangText.of(
                        "easyrollback.ok.rollback_done",
                        Integer.valueOf(totalChunks),
                        Integer.valueOf(restoredPlayers)),
                totalChunks);
    }
}
