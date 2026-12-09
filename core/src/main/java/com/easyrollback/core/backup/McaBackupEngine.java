package com.easyrollback.core.backup;

import com.easyrollback.core.model.BackupMetadata;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Coordinates differential MCA snapshot creation and safe restoration.
 */
public final class McaBackupEngine {

    private final McaDiffDetector diffDetector = new McaDiffDetector();
    private final BackupArchiveLayout archiveLayout = new BackupArchiveLayout();
    private final McaSafeReplacer safeReplacer = new McaSafeReplacer();

    public BackupMetadata createBackup(
            File backupRoot,
            int dimensionId,
            File regionDir,
            String latestBackupId,
            String note,
            boolean autoBackup) throws IOException {
        long now = System.currentTimeMillis();
        String backupId = generateBackupId(now);

        Map<String, McaFileFingerprint> previousFingerprints = archiveLayout.loadLatestFingerprints(
                backupRoot,
                dimensionId,
                latestBackupId);
        Map<String, String> mcaSourceMap = archiveLayout.loadMcaSourceMap(
                backupRoot,
                dimensionId,
                latestBackupId);

        McaDiffDetector.DiffResult diff = diffDetector.detectChanges(regionDir, previousFingerprints);
        List<File> changedFiles = diff.getChangedFiles();

        File snapshotRegionDir = archiveLayout.getSnapshotRegionDir(backupRoot, dimensionId, backupId);
        if (!snapshotRegionDir.exists() && !snapshotRegionDir.mkdirs()) {
            throw new IOException("Failed to create snapshot region directory: "
                    + snapshotRegionDir.getAbsolutePath());
        }

        List<String> archivedNames = new ArrayList<String>(changedFiles.size());
        long archivedBytes = 0L;

        for (File changedFile : changedFiles) {
            String name = changedFile.getName();
            File dest = new File(snapshotRegionDir, name);
            Files.copy(changedFile.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
            archivedNames.add(name);
            archivedBytes += dest.length();
            mcaSourceMap.put(name, backupId);
        }

        // Prune deleted region files from source map if no longer present in regionDir.
        mcaSourceMap.keySet().retainAll(diff.getCurrentFingerprints().keySet());

        BackupMetadata metadata = new BackupMetadata(
                BackupMetadata.CURRENT_FORMAT_VERSION,
                backupId,
                now,
                dimensionId,
                archivedNames,
                note,
                autoBackup,
                archivedBytes);

        archiveLayout.writeManifest(backupRoot, metadata, diff.getCurrentFingerprints(), mcaSourceMap);
        return metadata;
    }

    public void restoreMcaFiles(
            File backupRoot,
            int dimensionId,
            String backupId,
            File targetRegionDir,
            Collection<String> targetMcaNames) throws IOException {
        Map<String, File> toRestore = new LinkedHashMap<String, File>();
        if (targetMcaNames == null || targetMcaNames.isEmpty()) {
            Map<String, String> sourceMap = archiveLayout.loadMcaSourceMap(backupRoot, dimensionId, backupId);
            for (String mcaName : sourceMap.keySet()) {
                File archived = archiveLayout.resolveArchivedMcaFile(backupRoot, dimensionId, backupId, mcaName);
                toRestore.put(mcaName, archived);
            }
        } else {
            for (String mcaName : targetMcaNames) {
                File archived = archiveLayout.resolveArchivedMcaFile(backupRoot, dimensionId, backupId, mcaName);
                toRestore.put(mcaName, archived);
            }
        }
        safeReplacer.replaceFiles(targetRegionDir, toRestore);
    }

    public BackupArchiveLayout getArchiveLayout() {
        return archiveLayout;
    }

    private static String generateBackupId(long timestampMillis) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS");
        return sdf.format(new Date(timestampMillis));
    }
}
