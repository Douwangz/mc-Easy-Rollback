package com.easyrollback.core.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Version-independent configuration for disk-space optimization (GZIP/ZIP compression,
 * low-disk-space guard, tech-modpack folder exclusions) and asynchronous standalone
 * archive export / off-site cloud backup (local sync dir, WebDAV, or custom CLI hook).
 */
public final class StorageAndOffsiteConfig {

    public enum ArchiveTrigger {
        MANUAL_ONLY,
        ALL,
        EVERY_N_BACKUPS;

        public static ArchiveTrigger parse(String raw) {
            if (raw == null) {
                return MANUAL_ONLY;
            }
            String norm = raw.trim().toUpperCase(Locale.ROOT);
            for (ArchiveTrigger v : values()) {
                if (v.name().equals(norm)) {
                    return v;
                }
            }
            return MANUAL_ONLY;
        }
    }

    public enum OffsiteMode {
        DISABLED,
        LOCAL_COPY,
        WEBDAV,
        CUSTOM_COMMAND;

        public static OffsiteMode parse(String raw) {
            if (raw == null) {
                return DISABLED;
            }
            String norm = raw.trim().toUpperCase(Locale.ROOT);
            for (OffsiteMode v : values()) {
                if (v.name().equals(norm)) {
                    return v;
                }
            }
            return DISABLED;
        }
    }

    public static final boolean DEFAULT_COMPRESS_SNAPSHOTS = true;
    public static final int DEFAULT_COMPRESSION_LEVEL = 4;
    public static final int DEFAULT_MIN_FREE_DISK_SPACE_MB = 512;

    public static final boolean DEFAULT_ARCHIVE_ENABLED = false;
    public static final ArchiveTrigger DEFAULT_ARCHIVE_TRIGGER = ArchiveTrigger.MANUAL_ONLY;
    public static final int DEFAULT_ARCHIVE_EVERY_N_BACKUPS = 4;
    public static final int DEFAULT_MAX_LOCAL_ARCHIVES = 5;

    public static final OffsiteMode DEFAULT_OFFSITE_MODE = OffsiteMode.DISABLED;
    public static final boolean DEFAULT_DELETE_LOCAL_ARCHIVE_AFTER_UPLOAD = false;

    private final boolean compressSnapshots;
    private final int compressionLevel;
    private final int minFreeDiskSpaceMB;
    private final Set<String> extraExcludedFolders;

    private final boolean archiveEnabled;
    private final ArchiveTrigger archiveTrigger;
    private final int archiveEveryNBackups;
    private final int maxLocalArchives;
    private final String archiveOutputDir;

    private final OffsiteMode offsiteMode;
    private final String localCopyTargetDir;
    private final String webdavUrl;
    private final String webdavUsername;
    private final String webdavPassword;
    private final String customUploadCommand;
    private final boolean deleteLocalArchiveAfterUpload;

    public StorageAndOffsiteConfig(
            boolean compressSnapshots,
            int compressionLevel,
            int minFreeDiskSpaceMB,
            List<String> extraExcludedFolders,
            boolean archiveEnabled,
            ArchiveTrigger archiveTrigger,
            int archiveEveryNBackups,
            int maxLocalArchives,
            String archiveOutputDir,
            OffsiteMode offsiteMode,
            String localCopyTargetDir,
            String webdavUrl,
            String webdavUsername,
            String webdavPassword,
            String customUploadCommand,
            boolean deleteLocalArchiveAfterUpload) {
        this.compressSnapshots = compressSnapshots;
        this.compressionLevel = clamp(compressionLevel, 1, 9);
        this.minFreeDiskSpaceMB = clamp(minFreeDiskSpaceMB, 0, 102400);

        Set<String> excluded = new LinkedHashSet<String>();
        if (extraExcludedFolders != null) {
            for (String f : extraExcludedFolders) {
                if (f != null && !f.trim().isEmpty()) {
                    excluded.add(f.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        this.extraExcludedFolders = Collections.unmodifiableSet(excluded);

        this.archiveEnabled = archiveEnabled;
        this.archiveTrigger = archiveTrigger != null ? archiveTrigger : DEFAULT_ARCHIVE_TRIGGER;
        this.archiveEveryNBackups = clamp(archiveEveryNBackups, 1, 100);
        this.maxLocalArchives = clamp(maxLocalArchives, 1, 100);
        this.archiveOutputDir = trimOrEmpty(archiveOutputDir);

        this.offsiteMode = offsiteMode != null ? offsiteMode : DEFAULT_OFFSITE_MODE;
        this.localCopyTargetDir = trimOrEmpty(localCopyTargetDir);
        this.webdavUrl = trimOrEmpty(webdavUrl);
        this.webdavUsername = trimOrEmpty(webdavUsername);
        this.webdavPassword = webdavPassword != null ? webdavPassword : "";
        this.customUploadCommand = trimOrEmpty(customUploadCommand);
        this.deleteLocalArchiveAfterUpload = deleteLocalArchiveAfterUpload;
    }

    public static StorageAndOffsiteConfig defaults() {
        return new StorageAndOffsiteConfig(
                DEFAULT_COMPRESS_SNAPSHOTS,
                DEFAULT_COMPRESSION_LEVEL,
                DEFAULT_MIN_FREE_DISK_SPACE_MB,
                Collections.<String>emptyList(),
                DEFAULT_ARCHIVE_ENABLED,
                DEFAULT_ARCHIVE_TRIGGER,
                DEFAULT_ARCHIVE_EVERY_N_BACKUPS,
                DEFAULT_MAX_LOCAL_ARCHIVES,
                "",
                DEFAULT_OFFSITE_MODE,
                "",
                "",
                "",
                "",
                "",
                DEFAULT_DELETE_LOCAL_ARCHIVE_AFTER_UPLOAD);
    }

    public static List<String> parseCommaList(String raw) {
        List<String> out = new ArrayList<String>();
        if (raw == null || raw.trim().isEmpty()) {
            return out;
        }
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return out;
    }

    public boolean isCompressSnapshots() {
        return compressSnapshots;
    }

    public int getCompressionLevel() {
        return compressionLevel;
    }

    public int getMinFreeDiskSpaceMB() {
        return minFreeDiskSpaceMB;
    }

    public long getMinFreeDiskSpaceBytes() {
        return minFreeDiskSpaceMB * 1024L * 1024L;
    }

    public Set<String> getExtraExcludedFolders() {
        return extraExcludedFolders;
    }

    public boolean isArchiveEnabled() {
        return archiveEnabled || offsiteMode != OffsiteMode.DISABLED;
    }

    public ArchiveTrigger getArchiveTrigger() {
        return archiveTrigger;
    }

    public int getArchiveEveryNBackups() {
        return archiveEveryNBackups;
    }

    public int getMaxLocalArchives() {
        return maxLocalArchives;
    }

    public String getArchiveOutputDir() {
        return archiveOutputDir;
    }

    public OffsiteMode getOffsiteMode() {
        return offsiteMode;
    }

    public String getLocalCopyTargetDir() {
        return localCopyTargetDir;
    }

    public String getWebdavUrl() {
        return webdavUrl;
    }

    public String getWebdavUsername() {
        return webdavUsername;
    }

    public String getWebdavPassword() {
        return webdavPassword;
    }

    public String getCustomUploadCommand() {
        return customUploadCommand;
    }

    public boolean isDeleteLocalArchiveAfterUpload() {
        return deleteLocalArchiveAfterUpload;
    }

    private static String trimOrEmpty(String s) {
        return s != null ? s.trim() : "";
    }

    private static int clamp(int value, int min, int max) {
        if (value < min) {
            return min;
        }
        return Math.min(value, max);
    }
}
