package com.easyrollback.core.index;

import com.easyrollback.core.model.BackupMetadata;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-logic in-memory index manager for per-dimension backup metadata.
 *
 * <p>Keeps backup entries sorted in descending order by timestamp (newest first).
 */
public final class BackupIndexManager {

    private static final Comparator<BackupMetadata> NEWEST_FIRST = new Comparator<BackupMetadata>() {
        @Override
        public int compare(BackupMetadata a, BackupMetadata b) {
            return Long.compare(b.getTimestamp(), a.getTimestamp());
        }
    };

    private final Map<Integer, List<BackupMetadata>> byDimension = new HashMap<Integer, List<BackupMetadata>>();

    public synchronized void replaceDimensionBackups(int dimId, List<BackupMetadata> list) {
        List<BackupMetadata> copy = new ArrayList<BackupMetadata>();
        if (list != null) {
            copy.addAll(list);
        }
        Collections.sort(copy, NEWEST_FIRST);
        byDimension.put(dimId, copy);
    }

    public synchronized void addBackup(BackupMetadata metadata) {
        if (metadata == null) {
            return;
        }
        int dimId = metadata.getDimensionId();
        List<BackupMetadata> list = byDimension.get(dimId);
        if (list == null) {
            list = new ArrayList<BackupMetadata>();
            byDimension.put(dimId, list);
        }
        list.add(metadata);
        Collections.sort(list, NEWEST_FIRST);
    }

    public synchronized List<BackupMetadata> getBackupsForDimension(int dimId) {
        List<BackupMetadata> list = byDimension.get(dimId);
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(new ArrayList<BackupMetadata>(list));
    }

    public synchronized List<BackupMetadata> getAllBackups() {
        List<BackupMetadata> all = new ArrayList<BackupMetadata>();
        for (List<BackupMetadata> dimList : byDimension.values()) {
            all.addAll(dimList);
        }
        Collections.sort(all, NEWEST_FIRST);
        return Collections.unmodifiableList(all);
    }

    public synchronized BackupMetadata findById(int dimId, String backupId) {
        if (backupId == null || backupId.isEmpty()) {
            return null;
        }
        List<BackupMetadata> list = byDimension.get(dimId);
        if (list == null) {
            return null;
        }
        for (BackupMetadata item : list) {
            if (backupId.equals(item.getBackupId())) {
                return item;
            }
        }
        return null;
    }

    public synchronized boolean updateBackup(BackupMetadata updated) {
        if (updated == null || updated.getBackupId().isEmpty()) {
            return false;
        }
        List<BackupMetadata> list = byDimension.get(updated.getDimensionId());
        if (list == null) {
            return false;
        }
        for (int i = 0; i < list.size(); i++) {
            if (updated.getBackupId().equals(list.get(i).getBackupId())) {
                list.set(i, updated);
                Collections.sort(list, NEWEST_FIRST);
                return true;
            }
        }
        return false;
    }

    public synchronized boolean removeBackup(int dimId, String backupId) {
        if (backupId == null || backupId.isEmpty()) {
            return false;
        }
        List<BackupMetadata> list = byDimension.get(dimId);
        if (list == null) {
            return false;
        }
        for (int i = 0; i < list.size(); i++) {
            if (backupId.equals(list.get(i).getBackupId())) {
                list.remove(i);
                return true;
            }
        }
        return false;
    }

    public synchronized void clearDimension(int dimId) {
        byDimension.remove(dimId);
    }

    public boolean isFormatVersionSupported(int version) {
        return version >= 1 && version <= BackupMetadata.CURRENT_FORMAT_VERSION;
    }
}
