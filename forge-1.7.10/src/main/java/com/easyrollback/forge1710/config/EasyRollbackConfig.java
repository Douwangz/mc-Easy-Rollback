package com.easyrollback.forge1710.config;

import com.easyrollback.core.config.AutoBackupConfig;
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

    private static Configuration configuration;
    private static volatile AutoBackupConfig cached = AutoBackupConfig.defaults();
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

        if (configuration.hasChanged()) {
            configuration.save();
        }
    }

    public static AutoBackupConfig get() {
        return cached;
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
