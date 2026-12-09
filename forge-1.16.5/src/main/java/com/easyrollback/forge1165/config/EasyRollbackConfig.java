package com.easyrollback.forge1165.config;

import com.easyrollback.core.config.AutoBackupConfig;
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
