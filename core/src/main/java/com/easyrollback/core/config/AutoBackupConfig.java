package com.easyrollback.core.config;

/**
 * Version-independent configuration model for scheduled automatic backups and retention cleanup.
 */
public final class AutoBackupConfig {

    public static final boolean DEFAULT_ENABLED = true;
    public static final int DEFAULT_INTERVAL_MINUTES = 15;
    public static final int DEFAULT_MAX_BACKUPS_PER_DIM = 10;
    public static final int DEFAULT_MAX_STORAGE_MB_PER_DIM = 1024;
    public static final boolean DEFAULT_PROTECT_MANUAL_BACKUPS = true;
    public static final boolean DEFAULT_BACKUP_ONLY_WHEN_PLAYERS_ONLINE = true;
    public static final boolean DEFAULT_NOTIFY_IN_CHAT = true;
    public static final String DEFAULT_NOTIFY_PREFIX = "Easy Rollback";
    public static final String DEFAULT_NOTIFY_MESSAGE = "即将在10秒后进行备份";
    public static final int DEFAULT_ROLLBACK_COUNTDOWN_SECONDS = 5;
    public static final String DEFAULT_ROLLBACK_NOTIFY_MESSAGE = "即将执行回档，%d秒后开始，请暂勿操作方块！";

    private final boolean enabled;
    private final int intervalMinutes;
    private final int maxBackupsPerDimension;
    private final int maxStorageMBPerDimension;
    private final boolean protectManualBackups;
    private final boolean backupOnlyWhenPlayersOnline;
    private final boolean notifyInChat;
    private final String notifyPrefix;
    private final String notifyMessage;

    public AutoBackupConfig(
            boolean enabled,
            int intervalMinutes,
            int maxBackupsPerDimension,
            int maxStorageMBPerDimension,
            boolean protectManualBackups,
            boolean backupOnlyWhenPlayersOnline) {
        this(
                enabled,
                intervalMinutes,
                maxBackupsPerDimension,
                maxStorageMBPerDimension,
                protectManualBackups,
                backupOnlyWhenPlayersOnline,
                DEFAULT_NOTIFY_IN_CHAT,
                DEFAULT_NOTIFY_PREFIX,
                DEFAULT_NOTIFY_MESSAGE);
    }

    public AutoBackupConfig(
            boolean enabled,
            int intervalMinutes,
            int maxBackupsPerDimension,
            int maxStorageMBPerDimension,
            boolean protectManualBackups,
            boolean backupOnlyWhenPlayersOnline,
            boolean notifyInChat,
            String notifyPrefix,
            String notifyMessage) {
        this.enabled = enabled;
        this.intervalMinutes = clamp(intervalMinutes, 1, 1440);
        this.maxBackupsPerDimension = clamp(maxBackupsPerDimension, 1, 500);
        this.maxStorageMBPerDimension = clamp(maxStorageMBPerDimension, 64, 65536);
        this.protectManualBackups = protectManualBackups;
        this.backupOnlyWhenPlayersOnline = backupOnlyWhenPlayersOnline;
        this.notifyInChat = notifyInChat;
        this.notifyPrefix = (notifyPrefix != null && !notifyPrefix.trim().isEmpty())
                ? notifyPrefix.trim()
                : DEFAULT_NOTIFY_PREFIX;
        this.notifyMessage = (notifyMessage != null && !notifyMessage.trim().isEmpty())
                ? notifyMessage.trim()
                : DEFAULT_NOTIFY_MESSAGE;
    }

    public static AutoBackupConfig defaults() {
        return new AutoBackupConfig(
                DEFAULT_ENABLED,
                DEFAULT_INTERVAL_MINUTES,
                DEFAULT_MAX_BACKUPS_PER_DIM,
                DEFAULT_MAX_STORAGE_MB_PER_DIM,
                DEFAULT_PROTECT_MANUAL_BACKUPS,
                DEFAULT_BACKUP_ONLY_WHEN_PLAYERS_ONLINE,
                DEFAULT_NOTIFY_IN_CHAT,
                DEFAULT_NOTIFY_PREFIX,
                DEFAULT_NOTIFY_MESSAGE);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int getIntervalMinutes() {
        return intervalMinutes;
    }

    public long getIntervalTicks() {
        return intervalMinutes * 60L * 20L;
    }

    public int getMaxBackupsPerDimension() {
        return maxBackupsPerDimension;
    }

    public int getMaxStorageMBPerDimension() {
        return maxStorageMBPerDimension;
    }

    public long getMaxStorageBytes() {
        return maxStorageMBPerDimension * 1024L * 1024L;
    }

    public boolean isProtectManualBackups() {
        return protectManualBackups;
    }

    public boolean isBackupOnlyWhenPlayersOnline() {
        return backupOnlyWhenPlayersOnline;
    }

    public boolean isNotifyInChat() {
        return notifyInChat;
    }

    public String getNotifyPrefix() {
        return notifyPrefix;
    }

    public String getNotifyMessage() {
        return notifyMessage;
    }

    private static int clamp(int value, int min, int max) {
        if (value < min) {
            return min;
        }
        return Math.min(value, max);
    }
}
