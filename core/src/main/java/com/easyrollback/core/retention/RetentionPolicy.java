package com.easyrollback.core.retention;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.model.BackupMetadata;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-logic retention policy selecting old backups to prune by max count and storage cap.
 */
public final class RetentionPolicy {

    /**
     * Selects backups to delete from a dimension's list (expected newest-first).
     *
     * <p>Deletes oldest eligible snapshots first, always keeps at least 1 backup,
     * and respects {@link AutoBackupConfig#isProtectManualBackups()}.
     *
     * @return list of backups to delete in oldest-first order
     */
    public List<BackupMetadata> selectBackupsToDelete(
            List<BackupMetadata> newestFirstBackups,
            AutoBackupConfig config) {
        if (newestFirstBackups == null || newestFirstBackups.size() <= 1 || config == null) {
            return Collections.emptyList();
        }

        // Work on a copy ordered oldest-first for clean pruning.
        List<BackupMetadata> remainingOldestFirst = new ArrayList<BackupMetadata>(newestFirstBackups);
        Collections.reverse(remainingOldestFirst);

        long totalBytes = 0L;
        for (BackupMetadata meta : remainingOldestFirst) {
            totalBytes += meta.getSizeBytes();
        }

        int maxCount = config.getMaxBackupsPerDimension();
        long maxBytes = config.getMaxStorageBytes();
        boolean protectManual = config.isProtectManualBackups();

        List<BackupMetadata> toDelete = new ArrayList<BackupMetadata>();
        int remainingCount = remainingOldestFirst.size();

        for (BackupMetadata candidate : remainingOldestFirst) {
            if (remainingCount <= 1) {
                break;
            }
            if (remainingCount <= maxCount && totalBytes <= maxBytes) {
                break;
            }
            if (protectManual && !candidate.isAutoBackup()) {
                continue;
            }
            toDelete.add(candidate);
            remainingCount--;
            totalBytes -= candidate.getSizeBytes();
        }

        return toDelete;
    }
}
