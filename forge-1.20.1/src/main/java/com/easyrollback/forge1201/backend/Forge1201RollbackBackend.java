package com.easyrollback.forge1201.backend;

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
import com.easyrollback.forge1201.EasyRollbackMod;
import com.easyrollback.forge1201.backup.DimensionIdMapper;
import com.easyrollback.forge1201.backup.Forge1201WorldStorageHelper;
import com.easyrollback.forge1201.config.EasyRollbackConfig;
import com.easyrollback.forge1201.data.RollbackIndexData;
import com.easyrollback.forge1201.rollback.Forge1201HotRollbackEngine;
import com.easyrollback.forge1201.rollback.Forge1201PlayerStateManager;
import com.easyrollback.forge1201.rollback.ModDataHotReloadBridge;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.server.ServerLifecycleHooks;

public class Forge1201RollbackBackend implements IRollbackBackend {

    private final BackupIndexManager indexManager = new BackupIndexManager();
    private final McaBackupEngine backupEngine = new McaBackupEngine();
    private final WholeWorldBackupEngine wholeWorldEngine = new WholeWorldBackupEngine();
    private final PartialChunkBackupEngine partialEngine = new PartialChunkBackupEngine();
    private final RetentionPolicy retentionPolicy = new RetentionPolicy();
    private final Forge1201HotRollbackEngine hotRollbackEngine = new Forge1201HotRollbackEngine(backupEngine);

    @Override
    public int getSupportedFormatVersion() {
        return BackupMetadata.CURRENT_FORMAT_VERSION;
    }

    public void syncFromWorld(ServerLevel level, RollbackIndexData data) {
        if (level == null || data == null || !Level.OVERWORLD.equals(level.dimension())) {
            return;
        }
        indexManager.replaceDimensionBackups(BackupMetadata.WHOLE_WORLD_DIM_ID, data.getBackups());

        if (!data.isReadOnlyFutureFormat()) {
            File backupRoot = Forge1201WorldStorageHelper.getBackupRootDir(level.getServer());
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
                level.getDataStorage().save();
                EasyRollbackMod.LOGGER.info("Recovered committed backup index entries from disk after unexpected shutdown.");
            }
        }
    }

    @Override
    public List<BackupMetadata> listBackups(int dimensionId) {
        ServerLevel overworld = DimensionIdMapper.getOverworld();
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
            int dimensionId, int minChunkX, int maxChunkX, int minChunkZ, int maxChunkZ, String note) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        ServerLevel overworld = DimensionIdMapper.getOverworld();
        ServerLevel targetWorld = DimensionIdMapper.getLevel(server, dimensionId);
        if (overworld == null || targetWorld == null) {
            return null;
        }
        RollbackIndexData indexData = RollbackIndexData.getOrCreate(overworld);
        if (indexData.isReadOnlyFutureFormat()) {
            return null;
        }

        try {
            Forge1201WorldStorageHelper.flushWorldToDisk(targetWorld);
            File backupRoot = Forge1201WorldStorageHelper.getBackupRootDir(server);
            File regionDir = Forge1201WorldStorageHelper.getDimensionRegionDir(targetWorld);
            String effectiveNote = (note != null && !note.trim().isEmpty())
                    ? note.trim()
                    : BackupMetadata.formatTimestamp(System.currentTimeMillis());

            BackupMetadata metadata = partialEngine.createPartialBackup(
                    backupRoot, dimensionId, regionDir,
                    minChunkX, maxChunkX, minChunkZ, maxChunkZ, effectiveNote);

            File snapshotDir = partialEngine.getSnapshotDir(backupRoot, metadata.getBackupId());
            Forge1201WorldStorageHelper.copyMcaFolder(
                    Forge1201WorldStorageHelper.getDimensionEntitiesDir(targetWorld),
                    new File(snapshotDir, "entities"));

            indexData.addBackup(metadata);
            indexManager.addBackup(metadata);
            overworld.getDataStorage().save();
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
            ServerLevel overworld = DimensionIdMapper.getOverworld();
            if (overworld != null) {
                pruneWholeWorldBackups(overworld);
            }
        }
        return created;
    }

    public void runAutoBackupForLoadedWorlds() {
        AutoBackupConfig config = EasyRollbackConfig.get();
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        if (config.isBackupOnlyWhenPlayersOnline() && server.getPlayerList().getPlayers().isEmpty()) {
            return;
        }
        createAutoBackup(BackupMetadata.WHOLE_WORLD_DIM_ID, "");
    }

    public int pruneWholeWorldBackups(ServerLevel overworld) {
        return pruneWholeWorldBackups(overworld, null);
    }

    public int pruneWholeWorldBackups(ServerLevel overworld, String protectedBackupId) {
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

        File backupRoot = Forge1201WorldStorageHelper.getBackupRootDir(overworld.getServer());
        List<Integer> knownDims = collectKnownDimensionIds(overworld.getServer(), backupRoot);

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
                wholeWorldEngine.deleteWholeWorldSnapshot(backupRoot, victim.getBackupId(), remainingOldestFirst, knownDims);
                indexData.removeBackup(victim.getBackupId());
                indexManager.removeBackup(BackupMetadata.WHOLE_WORLD_DIM_ID, victim.getBackupId());
                deletedCount++;
            } catch (Exception e) {
                EasyRollbackMod.LOGGER.error("Failed to prune whole-world backup " + victim.getBackupId(), e);
            }
        }
        if (deletedCount > 0) {
            overworld.getDataStorage().save();
        }
        return deletedCount;
    }

    private List<Integer> collectKnownDimensionIds(MinecraftServer server, File backupRoot) {
        java.util.Set<Integer> dims = new java.util.LinkedHashSet<Integer>();
        if (server != null) {
            for (ServerLevel w : server.getAllLevels()) {
                if (w != null) {
                    dims.add(Integer.valueOf(DimensionIdMapper.toInt(w.dimension())));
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
        ServerLevel overworld = DimensionIdMapper.getOverworld();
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

        File backupRoot = Forge1201WorldStorageHelper.getBackupRootDir(overworld.getServer());
        List<Integer> knownDims = collectKnownDimensionIds(overworld.getServer(), backupRoot);
        try {
            if (target.isPartialChunks()) {
                partialEngine.deleteSnapshot(backupRoot, backupId);
            } else {
                wholeWorldEngine.deleteWholeWorldSnapshot(backupRoot, backupId, remainingOldestFirst, knownDims);
            }
            indexData.removeBackup(backupId);
            indexManager.removeBackup(BackupMetadata.WHOLE_WORLD_DIM_ID, backupId);
            overworld.getDataStorage().save();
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
        ServerLevel overworld = DimensionIdMapper.getOverworld();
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

        File backupRoot = Forge1201WorldStorageHelper.getBackupRootDir(overworld.getServer());
        List<Integer> knownDims = collectKnownDimensionIds(overworld.getServer(), backupRoot);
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
        overworld.getDataStorage().save();
        return RollbackResult.ok(LangText.of("easyrollback.ok.batch_delete", Integer.valueOf(deletedCount)), 0);
    }

    private BackupMetadata createWholeWorldBackupInternal(String note, boolean autoBackup) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        ServerLevel overworld = DimensionIdMapper.getOverworld();
        if (server == null || overworld == null) {
            return null;
        }
        RollbackIndexData indexData = RollbackIndexData.getOrCreate(overworld);
        if (indexData.isReadOnlyFutureFormat()) {
            return null;
        }

        try {
            Map<Integer, File> dimRegionDirs = new LinkedHashMap<Integer, File>();
            Map<Integer, ServerLevel> activeLevels = new LinkedHashMap<Integer, ServerLevel>();
            Map<Integer, List<int[]>> forcedByDim = new LinkedHashMap<Integer, List<int[]>>();
            for (ServerLevel w : server.getAllLevels()) {
                if (w == null) {
                    continue;
                }
                int dimId = DimensionIdMapper.toInt(w.dimension());
                if (EasyRollbackConfig.isDimensionBlacklisted(dimId)) {
                    continue;
                }
                File regionDir = Forge1201WorldStorageHelper.getDimensionRegionDir(w);
                if (regionDir != null && regionDir.isDirectory()) {
                    Forge1201WorldStorageHelper.flushWorldToDisk(w);
                    dimRegionDirs.put(Integer.valueOf(dimId), regionDir);
                    activeLevels.put(Integer.valueOf(dimId), w);
                    List<int[]> forcedList = new ArrayList<int[]>();
                    for (Long keyObj : w.getForcedChunks()) {
                        if (keyObj != null) {
                            long k = keyObj.longValue();
                            forcedList.add(new int[] {ChunkPos.getX(k), ChunkPos.getZ(k)});
                        }
                    }
                    if (!forcedList.isEmpty()) {
                        forcedByDim.put(Integer.valueOf(dimId), forcedList);
                    }
                }
            }

            syncFromWorld(overworld, indexData);
            List<BackupMetadata> existing = indexManager.getBackupsForDimension(BackupMetadata.WHOLE_WORLD_DIM_ID);
            String latestBackupId = existing.isEmpty() ? null : existing.get(0).getBackupId();

            File backupRoot = Forge1201WorldStorageHelper.getBackupRootDir(server);
            File worldRootDir = Forge1201WorldStorageHelper.getWorldRootDir(server);
            StorageAndOffsiteConfig storageCfg = EasyRollbackConfig.getStorageAndOffsite();

            if (!ensureSufficientDiskSpace(overworld, indexData, backupRoot, storageCfg, autoBackup)) {
                return null;
            }
            existing = indexManager.getBackupsForDimension(BackupMetadata.WHOLE_WORLD_DIM_ID);
            latestBackupId = existing.isEmpty() ? null : existing.get(0).getBackupId();

            String effectiveNote = (note != null && !note.trim().isEmpty())
                    ? note.trim()
                    : BackupMetadata.formatTimestamp(System.currentTimeMillis());

            ModDataHotReloadBridge.flushBeforeBackup(server, overworld);

            BackupMetadata metadata = wholeWorldEngine.createWholeWorldBackup(
                    backupRoot, worldRootDir, dimRegionDirs, latestBackupId, effectiveNote, autoBackup, storageCfg);

            File metaDir = wholeWorldEngine.getMetaSnapshotDir(backupRoot, metadata.getBackupId());
            File extraRoot = new File(metaDir, "extra_regions");
            for (Map.Entry<Integer, ServerLevel> entry : activeLevels.entrySet()) {
                File dimExtra = new File(extraRoot, "dim" + entry.getKey().intValue());
                Forge1201WorldStorageHelper.copyMcaFolder(
                        Forge1201WorldStorageHelper.getDimensionEntitiesDir(entry.getValue()),
                        new File(dimExtra, "entities"));
                Forge1201WorldStorageHelper.copyMcaFolder(
                        Forge1201WorldStorageHelper.getDimensionPoiDir(entry.getValue()),
                        new File(dimExtra, "poi"));
            }

            Forge1201PlayerStateManager.captureOnlinePlayers(
                    wholeWorldEngine.getOnlinePlayersDir(backupRoot, metadata.getBackupId()));
            wholeWorldEngine.writeForcedChunks(metaDir, forcedByDim);

            indexData.addBackup(metadata);
            indexManager.addBackup(metadata);
            overworld.getDataStorage().save();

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
            ServerLevel overworld,
            RollbackIndexData indexData,
            File backupRoot,
            StorageAndOffsiteConfig storageCfg,
            boolean autoBackup) {
        long minBytes = storageCfg.getMinFreeDiskSpaceBytes();
        if (minBytes <= 0L || backupRoot == null) {
            return true;
        }
        File probe = backupRoot.exists() ? backupRoot : backupRoot.getParentFile();
        if (probe == null || !probe.exists() || probe.getUsableSpace() >= minBytes) {
            return true;
        }
        EasyRollbackMod.LOGGER.warn(
                "Low free disk space ({} MB < {} MB threshold); running emergency auto-backup cleanup.",
                Long.valueOf(probe.getUsableSpace() / (1024L * 1024L)),
                Integer.valueOf(storageCfg.getMinFreeDiskSpaceMB()));
        List<Integer> knownDims = collectKnownDimensionIds(overworld.getServer(), backupRoot);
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
            overworld.getDataStorage().save();
        }
        if (probe.getUsableSpace() < minBytes && autoBackup) {
            EasyRollbackMod.LOGGER.warn("Skipping automatic backup: free disk space still below threshold.");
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

        ServerLevel overworld = DimensionIdMapper.getOverworld();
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
        overworld.getDataStorage().save();

        try {
            File backupRoot = Forge1201WorldStorageHelper.getBackupRootDir(overworld.getServer());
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

        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        ServerLevel overworld = DimensionIdMapper.getOverworld();
        if (server == null || overworld == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.overworld_not_loaded"));
        }

        File backupRoot = Forge1201WorldStorageHelper.getBackupRootDir(server);
        BackupMetadata targetMeta = indexManager.findById(BackupMetadata.WHOLE_WORLD_DIM_ID, request.getBackupId());
        if (targetMeta != null && targetMeta.isPartialChunks()) {
            ServerLevel targetWorld = DimensionIdMapper.getLevel(server, targetMeta.getDimensionId());
            if (targetWorld == null) {
                return RollbackResult.fail(LangText.of("easyrollback.err.dim_not_loaded"));
            }
            BackupMetadata preRollbackSnap = createWholeWorldBackupInternal(
                    BackupMetadata.makePreRollbackNote(System.currentTimeMillis()), true);
            File snapshotDir = partialEngine.getSnapshotDir(backupRoot, targetMeta.getBackupId());
            RollbackResult partialRes = hotRollbackEngine.rollbackPartialChunks(
                    targetWorld, snapshotDir,
                    targetMeta.getMinChunkX(), targetMeta.getMaxChunkX(),
                    targetMeta.getMinChunkZ(), targetMeta.getMaxChunkZ());
            if (partialRes.isSuccess() && preRollbackSnap != null) {
                pruneWholeWorldBackups(overworld, preRollbackSnap.getBackupId());
            }
            return partialRes;
        }

        BackupMetadata preRollbackSnap = createWholeWorldBackupInternal(
                BackupMetadata.makePreRollbackNote(System.currentTimeMillis()), true);

        File wholeWorldRoot = wholeWorldEngine.getWholeWorldRoot(backupRoot);
        File worldRootDir = Forge1201WorldStorageHelper.getWorldRootDir(server);
        File metaSnapshotDir = wholeWorldEngine.getMetaSnapshotDir(backupRoot, request.getBackupId());
        File extraRoot = new File(metaSnapshotDir, "extra_regions");

        int totalChunks = 0;
        for (ServerLevel level : server.getAllLevels()) {
            if (level == null) {
                continue;
            }
            int targetDim = DimensionIdMapper.toInt(level.dimension());
            if (EasyRollbackConfig.isDimensionBlacklisted(targetDim)) {
                continue;
            }
            File extraDimDir = new File(extraRoot, "dim" + targetDim);
            RollbackResult res = hotRollbackEngine.rollbackDimension(
                    level,
                    wholeWorldRoot,
                    extraDimDir,
                    targetDim,
                    request.getBackupId(),
                    wholeWorldEngine.readForcedChunks(metaSnapshotDir, targetDim));
            if (!res.isSuccess()) {
                return res;
            }
            totalChunks += res.getAffectedChunks();
        }

        int restoredPlayers = Forge1201PlayerStateManager.restoreAllPlayersAndWorldMeta(
                overworld, metaSnapshotDir, worldRootDir);

        wholeWorldEngine.restoreWorldExtraState(metaSnapshotDir, worldRootDir, EasyRollbackConfig.getStorageAndOffsite());
        ModDataHotReloadBridge.hotReloadAfterRollback(server, overworld, worldRootDir);

        if (preRollbackSnap != null) {
            pruneWholeWorldBackups(overworld, preRollbackSnap.getBackupId());
        }

        return RollbackResult.ok(
                LangText.of("easyrollback.ok.rollback_done", Integer.valueOf(totalChunks), Integer.valueOf(restoredPlayers)),
                totalChunks);
    }
}
