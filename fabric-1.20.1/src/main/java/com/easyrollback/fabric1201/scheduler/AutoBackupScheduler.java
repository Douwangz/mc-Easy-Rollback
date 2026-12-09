package com.easyrollback.fabric1201.scheduler;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.i18n.LangText;
import com.easyrollback.fabric1201.EasyRollbackFabricMod;
import com.easyrollback.fabric1201.config.EasyRollbackConfig;
import com.easyrollback.fabric1201.util.ServerChatHelper;
import net.minecraft.server.MinecraftServer;

public final class AutoBackupScheduler {

    public static final AutoBackupScheduler INSTANCE = new AutoBackupScheduler();
    private static final long WARNING_LEAD_TICKS = 200L;

    private long tickCounter = 0L;
    private boolean warningSentForCurrentCycle = false;

    private AutoBackupScheduler() {
    }

    public void resetTimer() {
        this.tickCounter = 0L;
        this.warningSentForCurrentCycle = false;
    }

    public void onServerTick(MinecraftServer server) {
        if (server == null) {
            resetTimer();
            return;
        }
        AutoBackupConfig config = EasyRollbackConfig.get();
        if (!config.isEnabled()) {
            resetTimer();
            return;
        }

        tickCounter++;
        long intervalTicks = config.getIntervalTicks();

        if (!warningSentForCurrentCycle
                && intervalTicks > WARNING_LEAD_TICKS
                && tickCounter == intervalTicks - WARNING_LEAD_TICKS) {
            warningSentForCurrentCycle = true;
            if (config.isNotifyInChat()) {
                String msg = AutoBackupConfig.DEFAULT_NOTIFY_MESSAGE.equals(config.getNotifyMessage())
                        ? LangText.of("easyrollback.chat.auto_backup_soon")
                        : config.getNotifyMessage();
                ServerChatHelper.broadcast(config.getNotifyPrefix(), msg);
            }
        }

        if (tickCounter >= intervalTicks) {
            resetTimer();
            EasyRollbackFabricMod.getBackend().runAutoBackupForLoadedWorlds();
            if (config.isNotifyInChat()) {
                ServerChatHelper.broadcast(
                        config.getNotifyPrefix(),
                        LangText.of("easyrollback.chat.auto_backup_done"));
            }
        }
    }
}
