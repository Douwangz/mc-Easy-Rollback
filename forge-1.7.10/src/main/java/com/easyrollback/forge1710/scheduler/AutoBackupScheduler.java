package com.easyrollback.forge1710.scheduler;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.i18n.LangText;
import com.easyrollback.forge1710.EasyRollbackMod;
import com.easyrollback.forge1710.config.EasyRollbackConfig;
import com.easyrollback.forge1710.util.ServerChatHelper;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

/**
 * Pure Forge {@link TickEvent.ServerTickEvent} scheduler for periodic auto-backups.
 *
 * <p>1.7.10 constraint: {@link TickEvent.ServerTickEvent} must be registered on
 * {@code FMLCommonHandler.instance().bus()} and guarded with {@link TickEvent.Phase#END}.
 */
public final class AutoBackupScheduler {

    public static final AutoBackupScheduler INSTANCE = new AutoBackupScheduler();
    private static final long WARNING_LEAD_TICKS = 200L; // 10 seconds * 20 TPS

    private long tickCounter = 0L;
    private boolean warningSentForCurrentCycle = false;

    private AutoBackupScheduler() {
    }

    public void resetTimer() {
        this.tickCounter = 0L;
        this.warningSentForCurrentCycle = false;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        AutoBackupConfig config = EasyRollbackConfig.get();
        if (!config.isEnabled()) {
            resetTimer();
            return;
        }

        WorldServer[] worlds = DimensionManager.getWorlds();
        if (worlds == null || worlds.length == 0) {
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
            EasyRollbackMod.getBackend().runAutoBackupForLoadedWorlds();
            if (config.isNotifyInChat()) {
                ServerChatHelper.broadcast(
                        config.getNotifyPrefix(),
                        LangText.of("easyrollback.chat.auto_backup_done"));
            }
        }
    }
}
