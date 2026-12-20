package com.easyrollback.forge1165.config;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.config.StorageAndOffsiteConfig;
import com.easyrollback.forge1165.scheduler.AutoBackupScheduler;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge 1.16.5 {@link ForgeConfigSpec} wrapper for Easy Rollback settings.
 */
public final class EasyRollbackConfig {

    public static final ForgeConfigSpec SPEC;

    private static final ForgeConfigSpec.BooleanValue ENABLED;
    private static final ForgeConfigSpec.IntValue INTERVAL_MINUTES;
    private static final ForgeConfigSpec.IntValue MAX_BACKUPS;
    private static final ForgeConfigSpec.IntValue MAX_STORAGE_MB;
    private static final ForgeConfigSpec.BooleanValue PROTECT_MANUAL;
    private static final ForgeConfigSpec.BooleanValue ONLY_WHEN_ONLINE;
    private static final ForgeConfigSpec.BooleanValue NOTIFY_IN_CHAT;
    private static final ForgeConfigSpec.ConfigValue<String> NOTIFY_PREFIX;
    private static final ForgeConfigSpec.ConfigValue<String> NOTIFY_MESSAGE;

    private static final ForgeConfigSpec.IntValue ROLLBACK_COUNTDOWN_SECONDS;
    private static final ForgeConfigSpec.ConfigValue<String> ROLLBACK_NOTIFY_MESSAGE;

    private static final ForgeConfigSpec.ConfigValue<List<? extends Integer>> BLACKLISTED_DIMENSIONS;
    private static final ForgeConfigSpec.BooleanValue INJECT_PAUSE_MENU_BUTTON;
    private static final ForgeConfigSpec.ConfigValue<String> OWNER_NAME;

    private static final ForgeConfigSpec.BooleanValue COMPRESS_SNAPSHOTS;
    private static final ForgeConfigSpec.IntValue COMPRESSION_LEVEL;
    private static final ForgeConfigSpec.IntValue MIN_FREE_DISK_SPACE_MB;
    private static final ForgeConfigSpec.ConfigValue<String> EXTRA_EXCLUDED_FOLDERS;

    private static final ForgeConfigSpec.BooleanValue ARCHIVE_ENABLED;
    private static final ForgeConfigSpec.ConfigValue<String> ARCHIVE_TRIGGER;
    private static final ForgeConfigSpec.IntValue ARCHIVE_EVERY_N;
    private static final ForgeConfigSpec.IntValue MAX_LOCAL_ARCHIVES;
    private static final ForgeConfigSpec.ConfigValue<String> ARCHIVE_OUTPUT_DIR;
    private static final ForgeConfigSpec.ConfigValue<String> OFFSITE_MODE;
    private static final ForgeConfigSpec.ConfigValue<String> LOCAL_COPY_TARGET_DIR;
    private static final ForgeConfigSpec.ConfigValue<String> WEBDAV_URL;
    private static final ForgeConfigSpec.ConfigValue<String> WEBDAV_USERNAME;
    private static final ForgeConfigSpec.ConfigValue<String> WEBDAV_PASSWORD;
    private static final ForgeConfigSpec.ConfigValue<String> CUSTOM_UPLOAD_COMMAND;
    private static final ForgeConfigSpec.BooleanValue DELETE_LOCAL_ARCHIVE_AFTER_UPLOAD;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.push("auto_backup");
        ENABLED = b.comment("Enable scheduled automatic backups.")
                .define("enabled", AutoBackupConfig.DEFAULT_ENABLED);
        INTERVAL_MINUTES = b.comment("Interval in minutes between automatic backups.")
                .defineInRange("intervalMinutes", AutoBackupConfig.DEFAULT_INTERVAL_MINUTES, 1, 1440);
        MAX_BACKUPS = b.comment("Maximum number of backups retained.")
                .defineInRange("maxBackupsPerDimension", AutoBackupConfig.DEFAULT_MAX_BACKUPS_PER_DIM, 1, 500);
        MAX_STORAGE_MB = b.comment("Maximum total disk space (MB) for backups.")
                .defineInRange("maxStorageMBPerDimension", AutoBackupConfig.DEFAULT_MAX_STORAGE_MB_PER_DIM, 64, 65536);
        PROTECT_MANUAL = b.comment("Keep manual backups from automatic retention cleanup.")
                .define("protectManualBackups", AutoBackupConfig.DEFAULT_PROTECT_MANUAL_BACKUPS);
        ONLY_WHEN_ONLINE = b.comment("Skip automatic backup when no players are online.")
                .define("backupOnlyWhenPlayersOnline", AutoBackupConfig.DEFAULT_BACKUP_ONLY_WHEN_PLAYERS_ONLINE);
        NOTIFY_IN_CHAT = b.comment("Broadcast an in-chat warning before scheduled automatic backups.")
                .define("notifyInChat", AutoBackupConfig.DEFAULT_NOTIFY_IN_CHAT);
        NOTIFY_PREFIX = b.comment("Sender prefix shown in chat for automatic backup notifications.")
                .define("notifyPrefix", AutoBackupConfig.DEFAULT_NOTIFY_PREFIX);
        NOTIFY_MESSAGE = b.comment("Message broadcast in chat 10 seconds before automatic backup.")
                .define("notifyMessage", AutoBackupConfig.DEFAULT_NOTIFY_MESSAGE);
        b.pop();

        b.push("rollback");
        ROLLBACK_COUNTDOWN_SECONDS = b.comment("Countdown seconds broadcast to all players before executing a rollback.")
                .defineInRange("rollbackCountdownSeconds", AutoBackupConfig.DEFAULT_ROLLBACK_COUNTDOWN_SECONDS, 0, 60);
        ROLLBACK_NOTIFY_MESSAGE = b.comment("Chat warning broadcast before rollback. Use %d for countdown seconds.")
                .define("rollbackNotifyMessage", AutoBackupConfig.DEFAULT_ROLLBACK_NOTIFY_MESSAGE);
        b.pop();

        b.push("compatibility");
        BLACKLISTED_DIMENSIONS = b.comment("Dimension IDs excluded from auto-backup and whole-world rollback.")
                .defineList("blacklistedDimensions", Collections.<Integer>emptyList(), o -> o instanceof Integer);
        INJECT_PAUSE_MENU_BUTTON = b.comment("Inject the rollback button into the ESC pause screen.")
                .define("injectPauseMenuButton", true);
        b.pop();

        b.push("permissions");
        OWNER_NAME = b.comment("Dedicated server owner username. Leave empty to treat OP level 4 players as owners.")
                .define("ownerName", "");
        b.pop();

        b.push("storage");
        COMPRESS_SNAPSHOTS = b.comment("GZIP-compress archived .mca region files and ZIP-compress world_extra mod data.")
                .define("compressSnapshots", StorageAndOffsiteConfig.DEFAULT_COMPRESS_SNAPSHOTS);
        COMPRESSION_LEVEL = b.comment("Deflate compression level (1=fastest, 4=balanced default, 9=smallest).")
                .defineInRange("compressionLevel", StorageAndOffsiteConfig.DEFAULT_COMPRESSION_LEVEL, 1, 9);
        MIN_FREE_DISK_SPACE_MB = b.comment("Minimum free disk space (MB) before backup. Triggers emergency prune if low; 0 disables.")
                .defineInRange("minFreeDiskSpaceMB", StorageAndOffsiteConfig.DEFAULT_MIN_FREE_DISK_SPACE_MB, 0, 102400);
        EXTRA_EXCLUDED_FOLDERS = b.comment("Comma-separated extra world-root folder names to exclude from world_extra snapshots.")
                .define("extraExcludedFolders", "");
        b.pop();

        b.push("offsite_archive");
        ARCHIVE_ENABLED = b.comment("Asynchronously export standalone restorable .zip archives in background.")
                .define("archiveEnabled", StorageAndOffsiteConfig.DEFAULT_ARCHIVE_ENABLED);
        ARCHIVE_TRIGGER = b.comment("When to export/upload standalone .zip archives: MANUAL_ONLY, ALL, or EVERY_N_BACKUPS.")
                .define("archiveTrigger", StorageAndOffsiteConfig.DEFAULT_ARCHIVE_TRIGGER.name());
        ARCHIVE_EVERY_N = b.comment("When archiveTrigger=EVERY_N_BACKUPS, export every N automatic backups (plus every manual backup).")
                .defineInRange("archiveEveryNBackups", StorageAndOffsiteConfig.DEFAULT_ARCHIVE_EVERY_N_BACKUPS, 1, 100);
        MAX_LOCAL_ARCHIVES = b.comment("Maximum number of local standalone .zip archives retained.")
                .defineInRange("maxLocalArchives", StorageAndOffsiteConfig.DEFAULT_MAX_LOCAL_ARCHIVES, 1, 100);
        ARCHIVE_OUTPUT_DIR = b.comment("Optional custom local directory for exported .zip archives.")
                .define("archiveOutputDir", "");
        OFFSITE_MODE = b.comment("Off-site delivery mode: DISABLED, LOCAL_COPY, WEBDAV, or CUSTOM_COMMAND.")
                .define("offsiteMode", StorageAndOffsiteConfig.DEFAULT_OFFSITE_MODE.name());
        LOCAL_COPY_TARGET_DIR = b.comment("Target folder path for offsiteMode=LOCAL_COPY.")
                .define("localCopyTargetDir", "");
        WEBDAV_URL = b.comment("Target directory URL for offsiteMode=WEBDAV.")
                .define("webdavUrl", "");
        WEBDAV_USERNAME = b.comment("Username for WebDAV Basic Auth.")
                .define("webdavUsername", "");
        WEBDAV_PASSWORD = b.comment("App password / token for WebDAV Basic Auth.")
                .define("webdavPassword", "");
        CUSTOM_UPLOAD_COMMAND = b.comment("Shell command for offsiteMode=CUSTOM_COMMAND. Placeholders: {file}, {name}.")
                .define("customUploadCommand", "");
        DELETE_LOCAL_ARCHIVE_AFTER_UPLOAD = b.comment("Delete local .zip archive after off-site upload succeeds.")
                .define("deleteLocalArchiveAfterUpload", StorageAndOffsiteConfig.DEFAULT_DELETE_LOCAL_ARCHIVE_AFTER_UPLOAD);
        b.pop();

        SPEC = b.build();
    }

    private EasyRollbackConfig() {
    }

    public static AutoBackupConfig get() {
        try {
            return new AutoBackupConfig(
                    ENABLED.get().booleanValue(),
                    INTERVAL_MINUTES.get().intValue(),
                    MAX_BACKUPS.get().intValue(),
                    MAX_STORAGE_MB.get().intValue(),
                    PROTECT_MANUAL.get().booleanValue(),
                    ONLY_WHEN_ONLINE.get().booleanValue(),
                    NOTIFY_IN_CHAT.get().booleanValue(),
                    NOTIFY_PREFIX.get(),
                    NOTIFY_MESSAGE.get());
        } catch (IllegalStateException ignored) {
            return AutoBackupConfig.defaults();
        }
    }

    public static StorageAndOffsiteConfig getStorageAndOffsite() {
        try {
            return new StorageAndOffsiteConfig(
                    COMPRESS_SNAPSHOTS.get().booleanValue(),
                    COMPRESSION_LEVEL.get().intValue(),
                    MIN_FREE_DISK_SPACE_MB.get().intValue(),
                    StorageAndOffsiteConfig.parseCommaList(EXTRA_EXCLUDED_FOLDERS.get()),
                    ARCHIVE_ENABLED.get().booleanValue(),
                    StorageAndOffsiteConfig.ArchiveTrigger.parse(ARCHIVE_TRIGGER.get()),
                    ARCHIVE_EVERY_N.get().intValue(),
                    MAX_LOCAL_ARCHIVES.get().intValue(),
                    ARCHIVE_OUTPUT_DIR.get(),
                    StorageAndOffsiteConfig.OffsiteMode.parse(OFFSITE_MODE.get()),
                    LOCAL_COPY_TARGET_DIR.get(),
                    WEBDAV_URL.get(),
                    WEBDAV_USERNAME.get(),
                    WEBDAV_PASSWORD.get(),
                    CUSTOM_UPLOAD_COMMAND.get(),
                    DELETE_LOCAL_ARCHIVE_AFTER_UPLOAD.get().booleanValue());
        } catch (IllegalStateException ignored) {
            return StorageAndOffsiteConfig.defaults();
        }
    }

    public static String getOwnerName() {
        try {
            String v = OWNER_NAME.get();
            return v != null ? v.trim() : "";
        } catch (IllegalStateException ignored) {
            return "";
        }
    }

    public static int getRollbackCountdownSeconds() {
        try {
            return ROLLBACK_COUNTDOWN_SECONDS.get().intValue();
        } catch (IllegalStateException ignored) {
            return AutoBackupConfig.DEFAULT_ROLLBACK_COUNTDOWN_SECONDS;
        }
    }

    public static String getRollbackNotifyMessage() {
        try {
            String v = ROLLBACK_NOTIFY_MESSAGE.get();
            return (v != null && !v.trim().isEmpty()) ? v.trim() : AutoBackupConfig.DEFAULT_ROLLBACK_NOTIFY_MESSAGE;
        } catch (IllegalStateException ignored) {
            return AutoBackupConfig.DEFAULT_ROLLBACK_NOTIFY_MESSAGE;
        }
    }

    public static boolean isDimensionBlacklisted(int dimensionId) {
        try {
            Set<Integer> set = new HashSet<Integer>(BLACKLISTED_DIMENSIONS.get());
            return set.contains(Integer.valueOf(dimensionId));
        } catch (IllegalStateException ignored) {
            return false;
        }
    }

    public static boolean isInjectPauseMenuButton() {
        try {
            return INJECT_PAUSE_MENU_BUTTON.get().booleanValue();
        } catch (IllegalStateException ignored) {
            return true;
        }
    }

    public static synchronized AutoBackupConfig updateAndSave(AutoBackupConfig next) {
        if (next == null) {
            return get();
        }
        ENABLED.set(Boolean.valueOf(next.isEnabled()));
        INTERVAL_MINUTES.set(Integer.valueOf(next.getIntervalMinutes()));
        MAX_BACKUPS.set(Integer.valueOf(next.getMaxBackupsPerDimension()));
        MAX_STORAGE_MB.set(Integer.valueOf(next.getMaxStorageMBPerDimension()));
        PROTECT_MANUAL.set(Boolean.valueOf(next.isProtectManualBackups()));
        ONLY_WHEN_ONLINE.set(Boolean.valueOf(next.isBackupOnlyWhenPlayersOnline()));
        NOTIFY_IN_CHAT.set(Boolean.valueOf(next.isNotifyInChat()));
        NOTIFY_PREFIX.set(next.getNotifyPrefix());
        NOTIFY_MESSAGE.set(next.getNotifyMessage());
        SPEC.save();
        AutoBackupScheduler.INSTANCE.resetTimer();
        return get();
    }
}
