package com.easyrollback.fabric1201.config;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.config.StorageAndOffsiteConfig;
import com.easyrollback.fabric1201.EasyRollbackFabricMod;
import com.easyrollback.fabric1201.scheduler.AutoBackupScheduler;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;

public final class EasyRollbackConfig {

    private static volatile AutoBackupConfig cached = AutoBackupConfig.defaults();
    private static volatile StorageAndOffsiteConfig storageAndOffsite = StorageAndOffsiteConfig.defaults();
    private static volatile int rollbackCountdownSeconds = AutoBackupConfig.DEFAULT_ROLLBACK_COUNTDOWN_SECONDS;
    private static volatile String rollbackNotifyMessage = AutoBackupConfig.DEFAULT_ROLLBACK_NOTIFY_MESSAGE;
    private static volatile Set<Integer> blacklistedDimensions = new HashSet<Integer>();
    private static volatile boolean injectPauseMenuButton = true;
    private static volatile String ownerName = "";

    private EasyRollbackConfig() {
    }

    private static File getConfigFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("easyrollback.properties").toFile();
    }

    public static synchronized void load() {
        File file = getConfigFile();
        Properties props = new Properties();
        if (file.isFile()) {
            try (InputStreamReader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
                props.load(reader);
            } catch (Exception e) {
                EasyRollbackFabricMod.LOGGER.warn("Failed to read easyrollback.properties", e);
            }
        }

        boolean enabled = Boolean.parseBoolean(props.getProperty("auto.enabled", Boolean.toString(AutoBackupConfig.DEFAULT_ENABLED)));
        int interval = clamp(parseInt(props.getProperty("auto.intervalMinutes"), AutoBackupConfig.DEFAULT_INTERVAL_MINUTES), 1, 1440);
        int maxCount = clamp(parseInt(props.getProperty("auto.maxBackupsPerDimension"), AutoBackupConfig.DEFAULT_MAX_BACKUPS_PER_DIM), 1, 500);
        int maxMb = clamp(parseInt(props.getProperty("auto.maxStorageMBPerDimension"), AutoBackupConfig.DEFAULT_MAX_STORAGE_MB_PER_DIM), 64, 65536);
        boolean protectManual = Boolean.parseBoolean(props.getProperty("auto.protectManualBackups", Boolean.toString(AutoBackupConfig.DEFAULT_PROTECT_MANUAL_BACKUPS)));
        boolean onlyOnline = Boolean.parseBoolean(props.getProperty("auto.backupOnlyWhenPlayersOnline", Boolean.toString(AutoBackupConfig.DEFAULT_BACKUP_ONLY_WHEN_PLAYERS_ONLINE)));
        boolean notifyChat = Boolean.parseBoolean(props.getProperty("auto.notifyInChat", Boolean.toString(AutoBackupConfig.DEFAULT_NOTIFY_IN_CHAT)));
        String notifyPrefix = props.getProperty("auto.notifyPrefix", AutoBackupConfig.DEFAULT_NOTIFY_PREFIX);
        String notifyMessage = props.getProperty("auto.notifyMessage", AutoBackupConfig.DEFAULT_NOTIFY_MESSAGE);

        cached = new AutoBackupConfig(enabled, interval, maxCount, maxMb, protectManual, onlyOnline, notifyChat, notifyPrefix, notifyMessage);

        rollbackCountdownSeconds = clamp(parseInt(props.getProperty("rollback.countdownSeconds"), AutoBackupConfig.DEFAULT_ROLLBACK_COUNTDOWN_SECONDS), 0, 60);
        String rbMsg = props.getProperty("rollback.notifyMessage", AutoBackupConfig.DEFAULT_ROLLBACK_NOTIFY_MESSAGE);
        rollbackNotifyMessage = (rbMsg != null && !rbMsg.trim().isEmpty()) ? rbMsg.trim() : AutoBackupConfig.DEFAULT_ROLLBACK_NOTIFY_MESSAGE;

        Set<Integer> bl = new HashSet<Integer>();
        String rawBl = props.getProperty("compatibility.blacklistedDimensions", "");
        if (!rawBl.trim().isEmpty()) {
            for (String s : rawBl.split(",")) {
                try {
                    bl.add(Integer.valueOf(Integer.parseInt(s.trim())));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        blacklistedDimensions = bl;
        injectPauseMenuButton = Boolean.parseBoolean(props.getProperty("compatibility.injectPauseMenuButton", "true"));
        ownerName = props.getProperty("permissions.ownerName", "").trim();

        boolean compressSnapshots = Boolean.parseBoolean(props.getProperty("storage.compressSnapshots", Boolean.toString(StorageAndOffsiteConfig.DEFAULT_COMPRESS_SNAPSHOTS)));
        int compressionLevel = clamp(parseInt(props.getProperty("storage.compressionLevel"), StorageAndOffsiteConfig.DEFAULT_COMPRESSION_LEVEL), 1, 9);
        int minFreeDiskMB = clamp(parseInt(props.getProperty("storage.minFreeDiskSpaceMB"), StorageAndOffsiteConfig.DEFAULT_MIN_FREE_DISK_SPACE_MB), 0, 102400);
        String extraExcluded = props.getProperty("storage.extraExcludedFolders", "");

        boolean archiveEnabled = Boolean.parseBoolean(props.getProperty("offsite.archiveEnabled", Boolean.toString(StorageAndOffsiteConfig.DEFAULT_ARCHIVE_ENABLED)));
        StorageAndOffsiteConfig.ArchiveTrigger archiveTrigger = StorageAndOffsiteConfig.ArchiveTrigger.parse(
                props.getProperty("offsite.archiveTrigger", StorageAndOffsiteConfig.DEFAULT_ARCHIVE_TRIGGER.name()));
        int archiveEveryN = clamp(parseInt(props.getProperty("offsite.archiveEveryNBackups"), StorageAndOffsiteConfig.DEFAULT_ARCHIVE_EVERY_N_BACKUPS), 1, 100);
        int maxLocalArchives = clamp(parseInt(props.getProperty("offsite.maxLocalArchives"), StorageAndOffsiteConfig.DEFAULT_MAX_LOCAL_ARCHIVES), 1, 100);
        String archiveOutputDir = props.getProperty("offsite.archiveOutputDir", "");
        StorageAndOffsiteConfig.OffsiteMode offsiteMode = StorageAndOffsiteConfig.OffsiteMode.parse(
                props.getProperty("offsite.mode", StorageAndOffsiteConfig.DEFAULT_OFFSITE_MODE.name()));
        String localCopyTargetDir = props.getProperty("offsite.localCopyTargetDir", "");
        String webdavUrl = props.getProperty("offsite.webdavUrl", "");
        String webdavUsername = props.getProperty("offsite.webdavUsername", "");
        String webdavPassword = props.getProperty("offsite.webdavPassword", "");
        String customUploadCommand = props.getProperty("offsite.customUploadCommand", "");
        boolean deleteLocalAfterUpload = Boolean.parseBoolean(props.getProperty("offsite.deleteLocalArchiveAfterUpload",
                Boolean.toString(StorageAndOffsiteConfig.DEFAULT_DELETE_LOCAL_ARCHIVE_AFTER_UPLOAD)));

        storageAndOffsite = new StorageAndOffsiteConfig(
                compressSnapshots, compressionLevel, minFreeDiskMB,
                StorageAndOffsiteConfig.parseCommaList(extraExcluded),
                archiveEnabled, archiveTrigger, archiveEveryN, maxLocalArchives, archiveOutputDir,
                offsiteMode, localCopyTargetDir, webdavUrl, webdavUsername, webdavPassword,
                customUploadCommand, deleteLocalAfterUpload);

        if (!file.exists()) {
            save();
        }
    }

    private static synchronized void save() {
        File file = getConfigFile();
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        Properties props = new Properties();
        AutoBackupConfig c = cached;
        props.setProperty("auto.enabled", Boolean.toString(c.isEnabled()));
        props.setProperty("auto.intervalMinutes", Integer.toString(c.getIntervalMinutes()));
        props.setProperty("auto.maxBackupsPerDimension", Integer.toString(c.getMaxBackupsPerDimension()));
        props.setProperty("auto.maxStorageMBPerDimension", Integer.toString(c.getMaxStorageMBPerDimension()));
        props.setProperty("auto.protectManualBackups", Boolean.toString(c.isProtectManualBackups()));
        props.setProperty("auto.backupOnlyWhenPlayersOnline", Boolean.toString(c.isBackupOnlyWhenPlayersOnline()));
        props.setProperty("auto.notifyInChat", Boolean.toString(c.isNotifyInChat()));
        props.setProperty("auto.notifyPrefix", c.getNotifyPrefix());
        props.setProperty("auto.notifyMessage", c.getNotifyMessage());
        props.setProperty("rollback.countdownSeconds", Integer.toString(rollbackCountdownSeconds));
        props.setProperty("rollback.notifyMessage", rollbackNotifyMessage);
        props.setProperty("compatibility.injectPauseMenuButton", Boolean.toString(injectPauseMenuButton));
        props.setProperty("permissions.ownerName", ownerName);

        StorageAndOffsiteConfig so = storageAndOffsite;
        props.setProperty("storage.compressSnapshots", Boolean.toString(so.isCompressSnapshots()));
        props.setProperty("storage.compressionLevel", Integer.toString(so.getCompressionLevel()));
        props.setProperty("storage.minFreeDiskSpaceMB", Integer.toString(so.getMinFreeDiskSpaceMB()));
        props.setProperty("storage.extraExcludedFolders", String.join(",", so.getExtraExcludedFolders()));
        props.setProperty("offsite.archiveEnabled", Boolean.toString(so.isArchiveEnabled() && so.getOffsiteMode() == StorageAndOffsiteConfig.OffsiteMode.DISABLED ? true : so.isArchiveEnabled()));
        props.setProperty("offsite.archiveTrigger", so.getArchiveTrigger().name());
        props.setProperty("offsite.archiveEveryNBackups", Integer.toString(so.getArchiveEveryNBackups()));
        props.setProperty("offsite.maxLocalArchives", Integer.toString(so.getMaxLocalArchives()));
        props.setProperty("offsite.archiveOutputDir", so.getArchiveOutputDir());
        props.setProperty("offsite.mode", so.getOffsiteMode().name());
        props.setProperty("offsite.localCopyTargetDir", so.getLocalCopyTargetDir());
        props.setProperty("offsite.webdavUrl", so.getWebdavUrl());
        props.setProperty("offsite.webdavUsername", so.getWebdavUsername());
        props.setProperty("offsite.webdavPassword", so.getWebdavPassword());
        props.setProperty("offsite.customUploadCommand", so.getCustomUploadCommand());
        props.setProperty("offsite.deleteLocalArchiveAfterUpload", Boolean.toString(so.isDeleteLocalArchiveAfterUpload()));

        StringBuilder blStr = new StringBuilder();
        for (Integer d : blacklistedDimensions) {
            if (blStr.length() > 0) {
                blStr.append(',');
            }
            blStr.append(d);
        }
        props.setProperty("compatibility.blacklistedDimensions", blStr.toString());

        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            props.store(writer, "Easy Rollback configuration");
        } catch (Exception e) {
            EasyRollbackFabricMod.LOGGER.warn("Failed to save easyrollback.properties", e);
        }
    }

    public static AutoBackupConfig get() {
        return cached;
    }

    public static StorageAndOffsiteConfig getStorageAndOffsite() {
        return storageAndOffsite;
    }

    public static String getOwnerName() {
        return ownerName;
    }

    public static int getRollbackCountdownSeconds() {
        return rollbackCountdownSeconds;
    }

    public static String getRollbackNotifyMessage() {
        return rollbackNotifyMessage;
    }

    public static boolean isDimensionBlacklisted(int dimensionId) {
        return blacklistedDimensions.contains(Integer.valueOf(dimensionId));
    }

    public static boolean isInjectPauseMenuButton() {
        return injectPauseMenuButton;
    }

    public static synchronized AutoBackupConfig updateAndSave(AutoBackupConfig next) {
        if (next == null) {
            return cached;
        }
        cached = next;
        save();
        AutoBackupScheduler.INSTANCE.resetTimer();
        return cached;
    }

    private static int parseInt(String raw, int def) {
        if (raw == null || raw.trim().isEmpty()) {
            return def;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return def;
        }
    }

    private static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }
}
