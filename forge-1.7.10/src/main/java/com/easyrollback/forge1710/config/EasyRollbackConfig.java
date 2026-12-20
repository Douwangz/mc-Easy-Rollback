package com.easyrollback.forge1710.config;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.config.StorageAndOffsiteConfig;
import com.easyrollback.forge1710.scheduler.AutoBackupScheduler;
import java.io.File;
import java.util.HashSet;
import java.util.Set;
import net.minecraftforge.common.config.Configuration;

/**
 * Forge 1.7.10 {@link Configuration} wrapper for Easy Rollback settings.
 */
public final class EasyRollbackConfig {

    private static final String CATEGORY_AUTO_BACKUP = "auto_backup";
    private static final String CATEGORY_ROLLBACK = "rollback";
    private static final String CATEGORY_COMPATIBILITY = "compatibility";
    private static final String CATEGORY_PERMISSIONS = "permissions";
    private static final String CATEGORY_STORAGE = "storage";
    private static final String CATEGORY_OFFSITE = "offsite_archive";

    private static Configuration configuration;
    private static volatile AutoBackupConfig cached = AutoBackupConfig.defaults();
    private static volatile StorageAndOffsiteConfig storageAndOffsite = StorageAndOffsiteConfig.defaults();
    private static volatile int rollbackCountdownSeconds = AutoBackupConfig.DEFAULT_ROLLBACK_COUNTDOWN_SECONDS;
    private static volatile String rollbackNotifyMessage = AutoBackupConfig.DEFAULT_ROLLBACK_NOTIFY_MESSAGE;
    private static volatile Set<Integer> blacklistedDimensions = new HashSet<Integer>();
    private static volatile boolean injectPauseMenuButton = true;
    private static volatile String ownerName = "";

    private EasyRollbackConfig() {
    }

    public static void init(File configFile) {
        configuration = new Configuration(configFile);
        loadFromConfiguration();
    }

    private static synchronized void loadFromConfiguration() {
        if (configuration == null) {
            return;
        }
        configuration.load();

        boolean enabled = configuration.getBoolean(
                "enabled",
                CATEGORY_AUTO_BACKUP,
                AutoBackupConfig.DEFAULT_ENABLED,
                "Enable scheduled automatic backups.");
        int intervalMinutes = configuration.getInt(
                "intervalMinutes",
                CATEGORY_AUTO_BACKUP,
                AutoBackupConfig.DEFAULT_INTERVAL_MINUTES,
                1,
                1440,
                "Interval in minutes between automatic backups.");
        int maxBackups = configuration.getInt(
                "maxBackupsPerDimension",
                CATEGORY_AUTO_BACKUP,
                AutoBackupConfig.DEFAULT_MAX_BACKUPS_PER_DIM,
                1,
                500,
                "Maximum number of backups retained per dimension.");
        int maxStorageMB = configuration.getInt(
                "maxStorageMBPerDimension",
                CATEGORY_AUTO_BACKUP,
                AutoBackupConfig.DEFAULT_MAX_STORAGE_MB_PER_DIM,
                64,
                65536,
                "Maximum total disk space (MB) for backups per dimension.");
        boolean protectManual = configuration.getBoolean(
                "protectManualBackups",
                CATEGORY_AUTO_BACKUP,
                AutoBackupConfig.DEFAULT_PROTECT_MANUAL_BACKUPS,
                "Keep manual backups from being deleted by automatic retention cleanup.");
        boolean onlyWhenPlayersOnline = configuration.getBoolean(
                "backupOnlyWhenPlayersOnline",
                CATEGORY_AUTO_BACKUP,
                AutoBackupConfig.DEFAULT_BACKUP_ONLY_WHEN_PLAYERS_ONLINE,
                "Skip automatic backup when no players are online.");
        boolean notifyInChat = configuration.getBoolean(
                "notifyInChat",
                CATEGORY_AUTO_BACKUP,
                AutoBackupConfig.DEFAULT_NOTIFY_IN_CHAT,
                "Broadcast an in-chat warning before scheduled automatic backups.");
        String notifyPrefix = configuration.getString(
                "notifyPrefix",
                CATEGORY_AUTO_BACKUP,
                AutoBackupConfig.DEFAULT_NOTIFY_PREFIX,
                "Sender prefix shown in chat for automatic backup notifications.");
        String notifyMessage = configuration.getString(
                "notifyMessage",
                CATEGORY_AUTO_BACKUP,
                AutoBackupConfig.DEFAULT_NOTIFY_MESSAGE,
                "Message broadcast in chat 10 seconds before automatic backup.");

        cached = new AutoBackupConfig(
                enabled,
                intervalMinutes,
                maxBackups,
                maxStorageMB,
                protectManual,
                onlyWhenPlayersOnline,
                notifyInChat,
                notifyPrefix,
                notifyMessage);

        rollbackCountdownSeconds = configuration.getInt(
                "rollbackCountdownSeconds",
                CATEGORY_ROLLBACK,
                AutoBackupConfig.DEFAULT_ROLLBACK_COUNTDOWN_SECONDS,
                0,
                60,
                "Countdown seconds broadcast to all players before executing a rollback.");
        String rbMsg = configuration.getString(
                "rollbackNotifyMessage",
                CATEGORY_ROLLBACK,
                AutoBackupConfig.DEFAULT_ROLLBACK_NOTIFY_MESSAGE,
                "Chat warning broadcast before rollback. Use %d for countdown seconds.");
        rollbackNotifyMessage = (rbMsg != null && !rbMsg.trim().isEmpty())
                ? rbMsg.trim()
                : AutoBackupConfig.DEFAULT_ROLLBACK_NOTIFY_MESSAGE;

        int[] blacklistArr = configuration.get(
                CATEGORY_COMPATIBILITY,
                "blacklistedDimensions",
                new int[0],
                "Dimension IDs excluded from auto-backup and whole-world rollback (useful for pocket/void mod dimensions).")
                .getIntList();
        Set<Integer> nextBlacklist = new HashSet<Integer>();
        if (blacklistArr != null) {
            for (int dimId : blacklistArr) {
                nextBlacklist.add(Integer.valueOf(dimId));
            }
        }
        blacklistedDimensions = nextBlacklist;

        injectPauseMenuButton = configuration.getBoolean(
                "injectPauseMenuButton",
                CATEGORY_COMPATIBILITY,
                true,
                "Inject the rollback button into GuiIngameMenu. Disable if a custom pause menu mod conflicts.");

        String configuredOwner = configuration.getString(
                "ownerName",
                CATEGORY_PERMISSIONS,
                "",
                "Dedicated server owner username. Leave empty to treat OP level 4 players as owners; singleplayer/LAN always uses the host player.");
        ownerName = configuredOwner != null ? configuredOwner.trim() : "";

        boolean compressSnapshots = configuration.getBoolean(
                "compressSnapshots", CATEGORY_STORAGE, StorageAndOffsiteConfig.DEFAULT_COMPRESS_SNAPSHOTS,
                "GZIP-compress archived .mca region files and ZIP-compress world_extra mod data to cut disk usage.");
        int compressionLevel = configuration.getInt(
                "compressionLevel", CATEGORY_STORAGE, StorageAndOffsiteConfig.DEFAULT_COMPRESSION_LEVEL, 1, 9,
                "Deflate compression level (1=fastest, 4=balanced default for small servers, 9=smallest).");
        int minFreeDiskSpaceMB = configuration.getInt(
                "minFreeDiskSpaceMB", CATEGORY_STORAGE, StorageAndOffsiteConfig.DEFAULT_MIN_FREE_DISK_SPACE_MB, 0, 102400,
                "Minimum free disk space (MB) required before creating a backup. Triggers emergency pruning if low; 0 disables.");
        String extraExcludedRaw = configuration.getString(
                "extraExcludedFolders", CATEGORY_STORAGE, "",
                "Comma-separated extra world-root folder names to skip during world_extra snapshots.");

        boolean archiveEnabled = configuration.getBoolean(
                "archiveEnabled", CATEGORY_OFFSITE, StorageAndOffsiteConfig.DEFAULT_ARCHIVE_ENABLED,
                "Asynchronously export standalone restorable .zip archives in background.");
        String archiveTriggerRaw = configuration.getString(
                "archiveTrigger", CATEGORY_OFFSITE, StorageAndOffsiteConfig.DEFAULT_ARCHIVE_TRIGGER.name(),
                "When to export/upload standalone .zip archives: MANUAL_ONLY, ALL, or EVERY_N_BACKUPS.");
        int archiveEveryN = configuration.getInt(
                "archiveEveryNBackups", CATEGORY_OFFSITE, StorageAndOffsiteConfig.DEFAULT_ARCHIVE_EVERY_N_BACKUPS, 1, 100,
                "When archiveTrigger=EVERY_N_BACKUPS, export every N automatic backups (plus every manual backup).");
        int maxLocalArchives = configuration.getInt(
                "maxLocalArchives", CATEGORY_OFFSITE, StorageAndOffsiteConfig.DEFAULT_MAX_LOCAL_ARCHIVES, 1, 100,
                "Maximum number of local standalone .zip archives retained in archives/.");
        String archiveOutputDir = configuration.getString(
                "archiveOutputDir", CATEGORY_OFFSITE, "",
                "Optional custom local directory for exported .zip archives. Leave empty for <backupRoot>/archives/.");
        String offsiteModeRaw = configuration.getString(
                "offsiteMode", CATEGORY_OFFSITE, StorageAndOffsiteConfig.DEFAULT_OFFSITE_MODE.name(),
                "Off-site delivery mode: DISABLED, LOCAL_COPY (NAS/sync folder), WEBDAV (Jianguoyun/Alist/Nextcloud), or CUSTOM_COMMAND (rclone/ossutil/s3/scp).");
        String localCopyTargetDir = configuration.getString(
                "localCopyTargetDir", CATEGORY_OFFSITE, "",
                "Target folder path for offsiteMode=LOCAL_COPY (e.g. NAS mount or OneDrive/Jianguoyun sync folder).");
        String webdavUrl = configuration.getString(
                "webdavUrl", CATEGORY_OFFSITE, "",
                "Target directory URL for offsiteMode=WEBDAV (e.g. https://dav.jianguoyun.com/dav/mc-backups/).");
        String webdavUsername = configuration.getString(
                "webdavUsername", CATEGORY_OFFSITE, "",
                "Username for WebDAV Basic Auth.");
        String webdavPassword = configuration.getString(
                "webdavPassword", CATEGORY_OFFSITE, "",
                "App password / token for WebDAV Basic Auth.");
        String customUploadCommand = configuration.getString(
                "customUploadCommand", CATEGORY_OFFSITE, "",
                "Shell command for offsiteMode=CUSTOM_COMMAND. Placeholders: {file} (full zip path), {name} (zip filename). Example: rclone copy \"{file}\" remote:mc-backups/");
        boolean deleteLocalAfterUpload = configuration.getBoolean(
                "deleteLocalArchiveAfterUpload", CATEGORY_OFFSITE, StorageAndOffsiteConfig.DEFAULT_DELETE_LOCAL_ARCHIVE_AFTER_UPLOAD,
                "Delete the local standalone .zip after off-site upload succeeds (useful for small VPS SSDs).");

        storageAndOffsite = new StorageAndOffsiteConfig(
                compressSnapshots, compressionLevel, minFreeDiskSpaceMB,
                StorageAndOffsiteConfig.parseCommaList(extraExcludedRaw),
                archiveEnabled, StorageAndOffsiteConfig.ArchiveTrigger.parse(archiveTriggerRaw),
                archiveEveryN, maxLocalArchives, archiveOutputDir,
                StorageAndOffsiteConfig.OffsiteMode.parse(offsiteModeRaw),
                localCopyTargetDir, webdavUrl, webdavUsername, webdavPassword,
                customUploadCommand, deleteLocalAfterUpload);

        if (configuration.hasChanged()) {
            configuration.save();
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
        if (configuration != null) {
            configuration.get(CATEGORY_AUTO_BACKUP, "enabled", AutoBackupConfig.DEFAULT_ENABLED)
                    .set(next.isEnabled());
            configuration.get(CATEGORY_AUTO_BACKUP, "intervalMinutes", AutoBackupConfig.DEFAULT_INTERVAL_MINUTES)
                    .set(next.getIntervalMinutes());
            configuration.get(CATEGORY_AUTO_BACKUP, "maxBackupsPerDimension", AutoBackupConfig.DEFAULT_MAX_BACKUPS_PER_DIM)
                    .set(next.getMaxBackupsPerDimension());
            configuration.get(CATEGORY_AUTO_BACKUP, "maxStorageMBPerDimension", AutoBackupConfig.DEFAULT_MAX_STORAGE_MB_PER_DIM)
                    .set(next.getMaxStorageMBPerDimension());
            configuration.get(CATEGORY_AUTO_BACKUP, "protectManualBackups", AutoBackupConfig.DEFAULT_PROTECT_MANUAL_BACKUPS)
                    .set(next.isProtectManualBackups());
            configuration.get(CATEGORY_AUTO_BACKUP, "backupOnlyWhenPlayersOnline", AutoBackupConfig.DEFAULT_BACKUP_ONLY_WHEN_PLAYERS_ONLINE)
                    .set(next.isBackupOnlyWhenPlayersOnline());
            configuration.get(CATEGORY_AUTO_BACKUP, "notifyInChat", AutoBackupConfig.DEFAULT_NOTIFY_IN_CHAT)
                    .set(next.isNotifyInChat());
            configuration.get(CATEGORY_AUTO_BACKUP, "notifyPrefix", AutoBackupConfig.DEFAULT_NOTIFY_PREFIX)
                    .set(next.getNotifyPrefix());
            configuration.get(CATEGORY_AUTO_BACKUP, "notifyMessage", AutoBackupConfig.DEFAULT_NOTIFY_MESSAGE)
                    .set(next.getNotifyMessage());
            configuration.save();
        }
        AutoBackupScheduler.INSTANCE.resetTimer();
        return cached;
    }
}
