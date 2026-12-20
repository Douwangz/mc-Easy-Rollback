package com.easyrollback.core.model;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * Version-independent metadata for a single backup snapshot.
 *
 * <p>Forward-compatibility note: {@link #formatVersion} is persisted with every index entry
 * so future versions can migrate or safely skip unknown formats without data loss.
 */
public final class BackupMetadata {

    public static final int CURRENT_FORMAT_VERSION = 1;
    public static final int WHOLE_WORLD_DIM_ID = Integer.MIN_VALUE;
    public static final String PRE_ROLLBACK_NOTE_PREFIX = "__PRE_ROLLBACK__:";

    private final int formatVersion;
    private final String backupId;
    private final long timestamp;
    private final int dimensionId;
    private final List<String> coveredMcaFiles;
    private final String note;
    private final boolean autoBackup;
    private final long sizeBytes;
    private final BackupScope scope;
    private final int minChunkX;
    private final int maxChunkX;
    private final int minChunkZ;
    private final int maxChunkZ;

    public BackupMetadata(
            int formatVersion,
            String backupId,
            long timestamp,
            int dimensionId,
            List<String> coveredMcaFiles,
            String note,
            boolean autoBackup,
            long sizeBytes) {
        this(
                formatVersion,
                backupId,
                timestamp,
                dimensionId,
                coveredMcaFiles,
                note,
                autoBackup,
                sizeBytes,
                BackupScope.WHOLE_WORLD,
                0, 0, 0, 0);
    }

    public BackupMetadata(
            int formatVersion,
            String backupId,
            long timestamp,
            int dimensionId,
            List<String> coveredMcaFiles,
            String note,
            boolean autoBackup,
            long sizeBytes,
            BackupScope scope) {
        this(
                formatVersion,
                backupId,
                timestamp,
                dimensionId,
                coveredMcaFiles,
                note,
                autoBackup,
                sizeBytes,
                scope,
                0, 0, 0, 0);
    }

    public BackupMetadata(
            int formatVersion,
            String backupId,
            long timestamp,
            int dimensionId,
            List<String> coveredMcaFiles,
            String note,
            boolean autoBackup,
            long sizeBytes,
            BackupScope scope,
            int minChunkX,
            int maxChunkX,
            int minChunkZ,
            int maxChunkZ) {
        this.formatVersion = formatVersion;
        this.backupId = backupId != null ? backupId : "";
        this.timestamp = timestamp;
        this.dimensionId = dimensionId;
        if (coveredMcaFiles == null || coveredMcaFiles.isEmpty()) {
            this.coveredMcaFiles = Collections.emptyList();
        } else {
            this.coveredMcaFiles = Collections.unmodifiableList(new ArrayList<String>(coveredMcaFiles));
        }
        this.note = note != null ? note : "";
        this.autoBackup = autoBackup;
        this.sizeBytes = Math.max(0L, sizeBytes);
        this.scope = scope != null ? scope : BackupScope.WHOLE_WORLD;
        this.minChunkX = Math.min(minChunkX, maxChunkX);
        this.maxChunkX = Math.max(minChunkX, maxChunkX);
        this.minChunkZ = Math.min(minChunkZ, maxChunkZ);
        this.maxChunkZ = Math.max(minChunkZ, maxChunkZ);
    }

    public int getFormatVersion() {
        return formatVersion;
    }

    public String getBackupId() {
        return backupId;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public int getDimensionId() {
        return dimensionId;
    }

    public List<String> getCoveredMcaFiles() {
        return coveredMcaFiles;
    }

    public String getNote() {
        return note;
    }

    public boolean isAutoBackup() {
        return autoBackup;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public BackupScope getScope() {
        return scope;
    }

    public boolean isWholeWorld() {
        return scope == BackupScope.WHOLE_WORLD;
    }

    public boolean isPartialChunks() {
        return scope == BackupScope.PARTIAL_CHUNKS;
    }

    public int getMinChunkX() {
        return minChunkX;
    }

    public int getMaxChunkX() {
        return maxChunkX;
    }

    public int getMinChunkZ() {
        return minChunkZ;
    }

    public int getMaxChunkZ() {
        return maxChunkZ;
    }

    public int getChunkWidth() {
        return (maxChunkX - minChunkX) + 1;
    }

    public int getChunkDepth() {
        return (maxChunkZ - minChunkZ) + 1;
    }

    public static String formatTimestamp(long timestampMillis) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        return sdf.format(new Date(timestampMillis));
    }

    public String getFormattedTimestamp() {
        return formatTimestamp(timestamp);
    }

    public static String makePreRollbackNote(long timestampMillis) {
        return PRE_ROLLBACK_NOTE_PREFIX + formatTimestamp(timestampMillis);
    }

    public boolean isPreRollbackBackup() {
        return note != null && note.startsWith(PRE_ROLLBACK_NOTE_PREFIX);
    }

    /**
     * Returns the user-facing backup name (custom note if set, otherwise formatted timestamp).
     */
    public String getDisplayName() {
        if (isPreRollbackBackup()) {
            String stripped = note.substring(PRE_ROLLBACK_NOTE_PREFIX.length()).trim();
            return stripped.isEmpty() ? getFormattedTimestamp() : stripped;
        }
        return (note != null && !note.trim().isEmpty()) ? note : getFormattedTimestamp();
    }

    public BackupMetadata withNote(String newNote) {
        return new BackupMetadata(
                formatVersion,
                backupId,
                timestamp,
                dimensionId,
                coveredMcaFiles,
                newNote,
                autoBackup,
                sizeBytes,
                scope,
                minChunkX,
                maxChunkX,
                minChunkZ,
                maxChunkZ);
    }

    /**
     * Returns a concise single-line summary suitable for GUI list rendering.
     */
    public String formatSummary() {
        String typeStr = autoBackup ? "[自动]" : "[手动]";
        return String.format(
                "%s %s | Dim %d | %d MCA",
                typeStr,
                getDisplayName(),
                dimensionId,
                coveredMcaFiles.size());
    }
}
