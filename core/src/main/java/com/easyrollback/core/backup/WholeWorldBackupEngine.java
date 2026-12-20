package com.easyrollback.core.backup;

import com.easyrollback.core.config.StorageAndOffsiteConfig;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.BackupScope;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Handles whole-world differential backups covering all loaded dimensions' MCA regions
 * plus {@code level.dat} and {@code playerdata/} under {@code <backupRoot>/whole_world/}.
 */
public final class WholeWorldBackupEngine {

    private static final String WHOLE_WORLD_DIR = "whole_world";
    private static final String META_DIR = "meta";
    private static final String WORLD_EXTRA_DIR = "world_extra";
    public static final String WORLD_EXTRA_ZIP_FILE = "world_extra.zip";
    private static final String WORLD_MANIFEST_FILE = "world_manifest.properties";
    private static final String FORCED_CHUNKS_FILE = "forced_chunks.properties";

    private final McaDiffDetector diffDetector = new McaDiffDetector();
    private final BackupArchiveLayout archiveLayout = new BackupArchiveLayout();

    public File getWholeWorldRoot(File backupRoot) {
        return new File(backupRoot, WHOLE_WORLD_DIR);
    }

    public File getMetaSnapshotDir(File backupRoot, String backupId) {
        return new File(new File(getWholeWorldRoot(backupRoot), META_DIR), backupId);
    }

    public File getOnlinePlayersDir(File backupRoot, String backupId) {
        return new File(getMetaSnapshotDir(backupRoot, backupId), "online_players");
    }

    public File getOfflinePlayerDataDir(File backupRoot, String backupId) {
        return new File(getMetaSnapshotDir(backupRoot, backupId), "playerdata");
    }

    public File getArchivedLevelDat(File backupRoot, String backupId) {
        return new File(getMetaSnapshotDir(backupRoot, backupId), "level.dat");
    }

    public File getWorldExtraDir(File metaSnapshotDir) {
        return new File(metaSnapshotDir, WORLD_EXTRA_DIR);
    }

    /**
     * Snapshots all world-scoped progression & third-party mod state directories under
     * {@code <worldRootDir>/} (e.g. {@code ftbquests/}, {@code ftbteams/}, {@code ftbchunks/},
     * {@code betterquesting/}, {@code HardcoreQuesting/}, {@code advancements/}, {@code stats/},
     * {@code data/*.dat}, {@code enderstorage/}, {@code AE2/}, {@code computer/}) while
     * excluding region/dimension/backup/config folders and Easy Rollback's own index/permission files.
     */
    public long snapshotWorldExtraState(File worldRootDir, File metaSnapshotDir) {
        return snapshotWorldExtraState(worldRootDir, metaSnapshotDir, StorageAndOffsiteConfig.defaults());
    }

    public long snapshotWorldExtraState(
            File worldRootDir,
            File metaSnapshotDir,
            StorageAndOffsiteConfig storageConfig) {
        if (worldRootDir == null || !worldRootDir.isDirectory() || metaSnapshotDir == null) {
            return 0L;
        }
        StorageAndOffsiteConfig cfg = storageConfig != null ? storageConfig : StorageAndOffsiteConfig.defaults();
        if (cfg.isCompressSnapshots()) {
            try {
                File destZip = new File(metaSnapshotDir, WORLD_EXTRA_ZIP_FILE);
                return CompressionUtils.zipWorldExtraFolders(
                        worldRootDir,
                        destZip,
                        cfg.getCompressionLevel(),
                        cfg.getExtraExcludedFolders());
            } catch (IOException ignored) {
                // Fall back to uncompressed copy if zipping fails unexpectedly.
            }
        }
        File extraDestRoot = getWorldExtraDir(metaSnapshotDir);
        File[] children = worldRootDir.listFiles();
        if (children == null) {
            return 0L;
        }
        long copiedBytes = 0L;
        for (File child : children) {
            String name = child.getName();
            if (!child.isDirectory() || isExcludedWorldRootFolder(name, cfg.getExtraExcludedFolders())) {
                continue;
            }
            copiedBytes += copyDirectoryFiltered(child, new File(extraDestRoot, name), name);
        }
        return copiedBytes;
    }

    /**
     * Restores archived world-scoped progression & mod state directories from
     * {@code <metaSnapshotDir>/world_extra.zip} (compressed) or legacy
     * {@code <metaSnapshotDir>/world_extra/} back onto {@code <worldRootDir>/}, removing
     * post-backup extra files inside those mirrored folders while strictly protecting
     * Easy Rollback's own {@code easyrollback_index.dat} and {@code easyrollback_permissions.dat}.
     */
    public int restoreWorldExtraState(File metaSnapshotDir, File worldRootDir) {
        return restoreWorldExtraState(metaSnapshotDir, worldRootDir, StorageAndOffsiteConfig.defaults());
    }

    public int restoreWorldExtraState(
            File metaSnapshotDir,
            File worldRootDir,
            StorageAndOffsiteConfig storageConfig) {
        if (metaSnapshotDir == null || worldRootDir == null || !worldRootDir.isDirectory()) {
            return 0;
        }
        StorageAndOffsiteConfig cfg = storageConfig != null ? storageConfig : StorageAndOffsiteConfig.defaults();
        File extraZip = new File(metaSnapshotDir, WORLD_EXTRA_ZIP_FILE);
        if (extraZip.isFile()) {
            return CompressionUtils.unzipWorldExtraFolders(extraZip, worldRootDir, cfg.getExtraExcludedFolders());
        }
        File extraSrcRoot = getWorldExtraDir(metaSnapshotDir);
        if (!extraSrcRoot.isDirectory()) {
            return 0;
        }
        File[] archivedDirs = extraSrcRoot.listFiles();
        if (archivedDirs == null) {
            return 0;
        }
        int restoredFiles = 0;
        for (File srcSubDir : archivedDirs) {
            if (!srcSubDir.isDirectory()) {
                continue;
            }
            String folderName = srcSubDir.getName();
            if (isExcludedWorldRootFolder(folderName, cfg.getExtraExcludedFolders())) {
                continue;
            }
            File targetSubDir = new File(worldRootDir, folderName);
            pruneUnarchivedFiles(targetSubDir, srcSubDir, folderName);
            restoredFiles += restoreDirectoryFiltered(srcSubDir, targetSubDir, folderName);
        }
        return restoredFiles;
    }

    static boolean isExcludedWorldRootFolder(String name, Set<String> extraExcluded) {
        if (name == null || name.isEmpty()) {
            return true;
        }
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        if (extraExcluded != null && extraExcluded.contains(lower)) {
            return true;
        }
        if (lower.startsWith("dim") && (lower.equals("dimensions") || lower.startsWith("dim-")
                || (lower.length() > 3 && Character.isDigit(lower.charAt(3))))) {
            return true;
        }
        return lower.equals("easyrollback_backups")
                || lower.equals("region")
                || lower.equals("entities")
                || lower.equals("poi")
                || lower.equals("playerdata")
                || lower.equals("datapacks")
                || lower.equals("serverconfig")
                || lower.equals("backups")
                || lower.equals("simplebackups")
                || lower.equals("ftbbackups")
                || lower.equals("aroma1997")
                || lower.equals("aroma1997backup")
                || lower.equals("dynmap")
                || lower.equals("bluemap")
                || lower.equals("journeymap")
                || lower.equals("xaero")
                || lower.equals("xaerominimap")
                || lower.equals("xaeroworldmap")
                || lower.equals("voxelmap")
                || lower.equals("schematics")
                || lower.equals("litematica")
                || lower.equals("worldedit")
                || lower.equals("logs")
                || lower.equals("crash-reports")
                || lower.equals("tmp")
                || lower.equals("cache");
    }

    static boolean isProtectedOrTransientFile(String relativePath, String fileName) {
        if (fileName == null || fileName.isEmpty()) {
            return true;
        }
        String lowerName = fileName.toLowerCase(java.util.Locale.ROOT);
        if (lowerName.equals("session.lock")
                || lowerName.endsWith(".lock")
                || lowerName.endsWith(".tmp")
                || lowerName.endsWith(".bak")
                || lowerName.equals("easyrollback_index.dat")
                || lowerName.equals("easyrollback_permissions.dat")) {
            return true;
        }
        if (relativePath != null) {
            String lowerRel = relativePath.replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
            if (lowerRel.equals("data/easyrollback_index.dat")
                    || lowerRel.equals("data/easyrollback_permissions.dat")) {
                return true;
            }
        }
        return false;
    }

    private static long copyDirectoryFiltered(File srcDir, File destDir, String relPrefix) {
        File[] children = srcDir.listFiles();
        if (children == null || children.length == 0) {
            return 0L;
        }
        long bytes = 0L;
        for (File child : children) {
            String childName = child.getName();
            String childRel = relPrefix + "/" + childName;
            if (child.isDirectory()) {
                bytes += copyDirectoryFiltered(child, new File(destDir, childName), childRel);
            } else if (child.isFile() && !isProtectedOrTransientFile(childRel, childName)) {
                try {
                    if (!destDir.exists() && !destDir.mkdirs()) {
                        continue;
                    }
                    File destFile = new File(destDir, childName);
                    Files.copy(child.toPath(), destFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    bytes += destFile.length();
                } catch (IOException ignored) {
                    // Skip unreadable/locked transient files without failing the backup.
                }
            }
        }
        return bytes;
    }

    private static void pruneUnarchivedFiles(File targetDir, File archivedDir, String relPrefix) {
        if (targetDir == null || !targetDir.isDirectory()) {
            return;
        }
        File[] existing = targetDir.listFiles();
        if (existing == null) {
            return;
        }
        for (File child : existing) {
            String childName = child.getName();
            String childRel = relPrefix + "/" + childName;
            if (isProtectedOrTransientFile(childRel, childName)) {
                continue;
            }
            File archivedMatch = new File(archivedDir, childName);
            if (child.isDirectory()) {
                if (!archivedMatch.isDirectory()) {
                    try {
                        deleteRecursively(child);
                    } catch (IOException ignored) {
                    }
                } else {
                    pruneUnarchivedFiles(child, archivedMatch, childRel);
                }
            } else if (child.isFile() && !archivedMatch.isFile()) {
                child.delete();
            }
        }
    }

    private static int restoreDirectoryFiltered(File srcDir, File targetDir, String relPrefix) {
        File[] children = srcDir.listFiles();
        if (children == null) {
            return 0;
        }
        int count = 0;
        for (File child : children) {
            String childName = child.getName();
            String childRel = relPrefix + "/" + childName;
            if (child.isDirectory()) {
                count += restoreDirectoryFiltered(child, new File(targetDir, childName), childRel);
            } else if (child.isFile() && !isProtectedOrTransientFile(childRel, childName)) {
                try {
                    if (!targetDir.exists() && !targetDir.mkdirs()) {
                        continue;
                    }
                    Files.copy(
                            child.toPath(),
                            new File(targetDir, childName).toPath(),
                            StandardCopyOption.REPLACE_EXISTING);
                    count++;
                } catch (IOException ignored) {
                    // Best-effort per-file restore so one locked handle never aborts rollback.
                }
            }
        }
        return count;
    }

    /**
     * Persists force-loaded / chunk-loader-pinned chunk coordinates per dimension so that
     * remote power plants or chunk-loaded automation bases that unloaded prior to rollback
     * are automatically woken back up after MCA restoration.
     */
    public void writeForcedChunks(File metaSnapshotDir, Map<Integer, List<int[]>> forcedChunksByDim) {
        if (metaSnapshotDir == null || forcedChunksByDim == null || forcedChunksByDim.isEmpty()) {
            return;
        }
        if (!metaSnapshotDir.exists() && !metaSnapshotDir.mkdirs()) {
            return;
        }
        Properties props = new Properties();
        for (Map.Entry<Integer, List<int[]>> entry : forcedChunksByDim.entrySet()) {
            List<int[]> coords = entry.getValue();
            if (coords == null || coords.isEmpty()) {
                continue;
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < coords.size(); i++) {
                int[] pair = coords.get(i);
                if (pair == null || pair.length < 2) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append(',');
                }
                sb.append(pair[0]).append(':').append(pair[1]);
            }
            if (sb.length() > 0) {
                props.setProperty("dim." + entry.getKey().intValue(), sb.toString());
            }
        }
        if (props.isEmpty()) {
            return;
        }
        File out = new File(metaSnapshotDir, FORCED_CHUNKS_FILE);
        try {
            OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(out), StandardCharsets.UTF_8);
            try {
                props.store(writer, "Easy Rollback force-loaded chunks snapshot");
            } finally {
                writer.close();
            }
        } catch (IOException ignored) {
            // Non-fatal optional hint file.
        }
    }

    public List<int[]> readForcedChunks(File metaSnapshotDir, int dimId) {
        List<int[]> result = new ArrayList<int[]>();
        if (metaSnapshotDir == null) {
            return result;
        }
        File file = new File(metaSnapshotDir, FORCED_CHUNKS_FILE);
        if (!file.isFile()) {
            return result;
        }
        Properties props = new Properties();
        try {
            InputStreamReader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8);
            try {
                props.load(reader);
            } finally {
                reader.close();
            }
        } catch (IOException e) {
            return result;
        }
        String raw = props.getProperty("dim." + dimId, "");
        if (raw == null || raw.trim().isEmpty()) {
            return result;
        }
        String[] parts = raw.split(",");
        for (String part : parts) {
            int sep = part.indexOf(':');
            if (sep > 0 && sep < part.length() - 1) {
                try {
                    int cx = Integer.parseInt(part.substring(0, sep).trim());
                    int cz = Integer.parseInt(part.substring(sep + 1).trim());
                    result.add(new int[] {cx, cz});
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return result;
    }

    public void restoreOfflinePlayerData(File backupRoot, String backupId, File worldRootDir) throws IOException {
        if (backupRoot == null || worldRootDir == null || backupId == null || backupId.isEmpty()) {
            return;
        }
        File archivedPlayerDir = getOfflinePlayerDataDir(backupRoot, backupId);
        if (!archivedPlayerDir.isDirectory()) {
            return;
        }
        File targetPlayerDir = new File(worldRootDir, "playerdata");
        if (!targetPlayerDir.exists() && !targetPlayerDir.mkdirs()) {
            throw new IOException("Failed to create target playerdata dir: " + targetPlayerDir.getAbsolutePath());
        }
        File[] files = archivedPlayerDir.listFiles();
        if (files != null) {
            for (File pf : files) {
                if (pf.isFile()) {
                    Files.copy(
                            pf.toPath(),
                            new File(targetPlayerDir, pf.getName()).toPath(),
                            StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    public BackupMetadata createWholeWorldBackup(
            File backupRoot,
            File worldRootDir,
            Map<Integer, File> dimensionRegionDirs,
            String latestBackupId,
            String note,
            boolean autoBackup) throws IOException {
        return createWholeWorldBackup(
                backupRoot,
                worldRootDir,
                dimensionRegionDirs,
                latestBackupId,
                note,
                autoBackup,
                StorageAndOffsiteConfig.defaults());
    }

    public BackupMetadata createWholeWorldBackup(
            File backupRoot,
            File worldRootDir,
            Map<Integer, File> dimensionRegionDirs,
            String latestBackupId,
            String note,
            boolean autoBackup,
            StorageAndOffsiteConfig storageConfig) throws IOException {
        StorageAndOffsiteConfig cfg = storageConfig != null ? storageConfig : StorageAndOffsiteConfig.defaults();
        long now = System.currentTimeMillis();
        String backupId = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS").format(new Date(now));
        File wholeWorldRoot = getWholeWorldRoot(backupRoot);

        List<String> coveredMcaNames = new ArrayList<String>();
        List<String> dimIdsStr = new ArrayList<String>();
        long totalArchivedBytes = 0L;

        for (Map.Entry<Integer, File> entry : dimensionRegionDirs.entrySet()) {
            int dimId = entry.getKey().intValue();
            File regionDir = entry.getValue();
            dimIdsStr.add(Integer.toString(dimId));

            Map<String, McaFileFingerprint> prevFps = archiveLayout.loadLatestFingerprints(
                    wholeWorldRoot,
                    dimId,
                    latestBackupId);
            Map<String, String> sourceMap = archiveLayout.loadMcaSourceMap(
                    wholeWorldRoot,
                    dimId,
                    latestBackupId);

            McaDiffDetector.DiffResult diff = diffDetector.detectChanges(regionDir, prevFps);
            File snapshotRegionDir = archiveLayout.getSnapshotRegionDir(wholeWorldRoot, dimId, backupId);
            if (!snapshotRegionDir.exists() && !snapshotRegionDir.mkdirs()) {
                throw new IOException("Failed to create whole-world snapshot region dir: "
                        + snapshotRegionDir.getAbsolutePath());
            }

            List<String> dimChanged = new ArrayList<String>();
            long dimBytes = 0L;
            for (File changedFile : diff.getChangedFiles()) {
                String name = changedFile.getName();
                long len;
                if (cfg.isCompressSnapshots()) {
                    File destGz = new File(snapshotRegionDir, name + BackupArchiveLayout.GZIP_SUFFIX);
                    len = CompressionUtils.gzipCompress(changedFile, destGz, cfg.getCompressionLevel());
                } else {
                    File dest = new File(snapshotRegionDir, name);
                    Files.copy(changedFile.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    len = dest.length();
                }
                dimChanged.add(name);
                coveredMcaNames.add("dim" + dimId + ":" + name);
                dimBytes += len;
                totalArchivedBytes += len;
                sourceMap.put(name, backupId);
            }
            sourceMap.keySet().retainAll(diff.getCurrentFingerprints().keySet());

            BackupMetadata dimStub = new BackupMetadata(
                    BackupMetadata.CURRENT_FORMAT_VERSION,
                    backupId,
                    now,
                    dimId,
                    dimChanged,
                    note,
                    autoBackup,
                    dimBytes);
            archiveLayout.writeManifest(wholeWorldRoot, dimStub, diff.getCurrentFingerprints(), sourceMap);
        }

        // Copy level.dat and playerdata/*.dat into meta/<backupId>/
        File metaSnapshotDir = new File(new File(wholeWorldRoot, META_DIR), backupId);
        if (!metaSnapshotDir.exists() && !metaSnapshotDir.mkdirs()) {
            throw new IOException("Failed to create meta snapshot dir: " + metaSnapshotDir.getAbsolutePath());
        }

        if (worldRootDir != null) {
            File levelDat = new File(worldRootDir, "level.dat");
            if (levelDat.isFile()) {
                File destLevelDat = new File(metaSnapshotDir, "level.dat");
                Files.copy(levelDat.toPath(), destLevelDat.toPath(), StandardCopyOption.REPLACE_EXISTING);
                totalArchivedBytes += destLevelDat.length();
            }

            File playerDataDir = new File(worldRootDir, "playerdata");
            if (playerDataDir.isDirectory()) {
                File destPlayerDir = new File(metaSnapshotDir, "playerdata");
                if (!destPlayerDir.exists() && !destPlayerDir.mkdirs()) {
                    throw new IOException("Failed to create playerdata dir: " + destPlayerDir.getAbsolutePath());
                }
                File[] playerFiles = playerDataDir.listFiles();
                if (playerFiles != null) {
                    for (File pf : playerFiles) {
                        if (pf.isFile()) {
                            File destPf = new File(destPlayerDir, pf.getName());
                            Files.copy(pf.toPath(), destPf.toPath(), StandardCopyOption.REPLACE_EXISTING);
                            totalArchivedBytes += destPf.length();
                        }
                    }
                }
            }

            // Snapshot world-scoped progression & third-party mod state (FTB Quests/Teams/Chunks,
            // BetterQuesting, Advancements, Stats, data/*.dat excluding Easy Rollback's own files, etc.)
            totalArchivedBytes += snapshotWorldExtraState(worldRootDir, metaSnapshotDir, cfg);
        }

        Properties worldProps = new Properties();
        worldProps.setProperty("backupId", backupId);
        worldProps.setProperty("timestamp", Long.toString(now));
        worldProps.setProperty("note", note != null ? note : "");
        worldProps.setProperty("autoBackup", Boolean.toString(autoBackup));
        worldProps.setProperty("sizeBytes", Long.toString(totalArchivedBytes));
        worldProps.setProperty("changedFiles", joinComma(coveredMcaNames));
        worldProps.setProperty("dimensions", joinComma(dimIdsStr));
        writeWorldManifest(metaSnapshotDir, worldProps);

        return new BackupMetadata(
                BackupMetadata.CURRENT_FORMAT_VERSION,
                backupId,
                now,
                BackupMetadata.WHOLE_WORLD_DIM_ID,
                coveredMcaNames,
                note,
                autoBackup,
                totalArchivedBytes,
                BackupScope.WHOLE_WORLD);
    }

    public void updateWholeWorldNote(File backupRoot, String backupId, String newNote) throws IOException {
        File metaDir = new File(new File(getWholeWorldRoot(backupRoot), META_DIR), backupId);
        File manifest = new File(metaDir, WORLD_MANIFEST_FILE);
        if (!manifest.isFile()) {
            return;
        }
        Properties props = new Properties();
        InputStreamReader reader = new InputStreamReader(new FileInputStream(manifest), StandardCharsets.UTF_8);
        try {
            props.load(reader);
        } finally {
            reader.close();
        }
        props.setProperty("note", newNote != null ? newNote : "");
        writeWorldManifest(metaDir, props);
    }

    public void deleteWholeWorldSnapshot(
            File backupRoot,
            String deleteBackupId,
            List<String> remainingOldestFirst,
            Collection<Integer> knownDimIds) throws IOException {
        File wholeWorldRoot = getWholeWorldRoot(backupRoot);
        if (knownDimIds != null) {
            for (Integer dimId : knownDimIds) {
                archiveLayout.promoteAndDeleteSnapshot(
                        wholeWorldRoot,
                        dimId.intValue(),
                        deleteBackupId,
                        remainingOldestFirst);
            }
        }
        File metaDir = new File(new File(wholeWorldRoot, META_DIR), deleteBackupId);
        deleteRecursively(metaDir);
    }

    public List<BackupMetadata> scanCommittedSnapshots(File backupRoot) {
        List<BackupMetadata> committed = new ArrayList<BackupMetadata>();
        if (backupRoot == null) {
            return committed;
        }
        File metaRoot = new File(getWholeWorldRoot(backupRoot), META_DIR);
        if (!metaRoot.isDirectory()) {
            return committed;
        }
        File[] dirs = metaRoot.listFiles();
        if (dirs == null) {
            return committed;
        }
        for (File dir : dirs) {
            if (!dir.isDirectory()) {
                continue;
            }
            File manifest = new File(dir, WORLD_MANIFEST_FILE);
            if (!manifest.isFile()) {
                // Incomplete snapshot left by a mid-backup crash; skip safely.
                continue;
            }
            try {
                Properties props = new Properties();
                InputStreamReader reader = new InputStreamReader(new FileInputStream(manifest), StandardCharsets.UTF_8);
                try {
                    props.load(reader);
                } finally {
                    reader.close();
                }
                String backupId = props.getProperty("backupId", dir.getName());
                long timestamp = Long.parseLong(props.getProperty("timestamp", "0"));
                String note = props.getProperty("note", "");
                boolean autoBackup = Boolean.parseBoolean(props.getProperty("autoBackup", "false"));
                long sizeBytes = Long.parseLong(props.getProperty("sizeBytes", "0"));
                String changedRaw = props.getProperty("changedFiles", "");
                List<String> covered = new ArrayList<String>();
                if (!changedRaw.isEmpty()) {
                    String[] parts = changedRaw.split(",");
                    for (String p : parts) {
                        if (!p.isEmpty()) {
                            covered.add(p);
                        }
                    }
                }
                committed.add(new BackupMetadata(
                        BackupMetadata.CURRENT_FORMAT_VERSION,
                        backupId,
                        timestamp,
                        BackupMetadata.WHOLE_WORLD_DIM_ID,
                        covered,
                        note,
                        autoBackup,
                        sizeBytes,
                        BackupScope.WHOLE_WORLD));
            } catch (Exception ignored) {
                // Corrupted manifest skipped.
            }
        }
        return committed;
    }

    private static void writeWorldManifest(File metaDir, Properties props) throws IOException {
        File tmp = new File(metaDir, WORLD_MANIFEST_FILE + ".tmp");
        File manifest = new File(metaDir, WORLD_MANIFEST_FILE);
        OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8);
        try {
            props.store(writer, "Easy Rollback whole-world snapshot manifest");
        } finally {
            writer.close();
        }
        Files.move(tmp.toPath(), manifest.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    private static void deleteRecursively(File target) throws IOException {
        if (target == null || !target.exists()) {
            return;
        }
        if (target.isDirectory()) {
            File[] children = target.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        Files.deleteIfExists(target.toPath());
    }

    private static String joinComma(List<String> items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(items.get(i));
        }
        return sb.toString();
    }
}
