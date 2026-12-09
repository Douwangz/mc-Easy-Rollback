package com.easyrollback.forge1122.rollback;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.RollbackRequest;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1122.EasyRollbackMod;
import com.easyrollback.forge1122.config.EasyRollbackConfig;
import com.easyrollback.forge1122.network.NetworkHandler;
import com.easyrollback.forge1122.network.packet.S2CRollbackResultPacket;
import com.easyrollback.forge1122.util.ServerChatHelper;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * Broadcasts a server-wide warning to all online players and waits a short countdown
 * before executing hot rollback on the main server thread.
 */
public final class PendingRollbackScheduler {

    public static final PendingRollbackScheduler INSTANCE = new PendingRollbackScheduler();

    private static final class PendingTask {
        final EntityPlayerMP requester;
        final RollbackRequest request;
        int ticksRemaining;

        PendingTask(EntityPlayerMP requester, RollbackRequest request, int ticksRemaining) {
            this.requester = requester;
            this.request = request;
            this.ticksRemaining = ticksRemaining;
        }
    }

    private PendingTask pendingTask = null;

    private PendingRollbackScheduler() {
    }

    public synchronized RollbackResult scheduleRollback(EntityPlayerMP requester, RollbackRequest request) {
        if (request == null || request.getBackupId().isEmpty()) {
            return RollbackResult.fail(LangText.of("easyrollback.err.invalid_request"));
        }
        if (pendingTask != null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.rollback_pending"));
        }

        int countdownSeconds = EasyRollbackConfig.getRollbackCountdownSeconds();
        String prefix = EasyRollbackConfig.get().getNotifyPrefix();

        if (countdownSeconds <= 0) {
            ServerChatHelper.broadcast(prefix, LangText.of("easyrollback.chat.rollback_now"));
            RollbackResult result = EasyRollbackMod.getBackend().executeRollback(request);
            ServerChatHelper.broadcast(prefix, result.getMessage());
            return result;
        }

        String rawTemplate = EasyRollbackConfig.getRollbackNotifyMessage();
        String warning = AutoBackupConfig.DEFAULT_ROLLBACK_NOTIFY_MESSAGE.equals(rawTemplate)
                ? LangText.of("easyrollback.chat.rollback_countdown", Integer.valueOf(countdownSeconds))
                : formatCountdownMessage(rawTemplate, countdownSeconds);

        ServerChatHelper.broadcast(prefix, warning);
        pendingTask = new PendingTask(requester, request, countdownSeconds * 20);
        return RollbackResult.ok(
                LangText.of("easyrollback.ok.rollback_scheduled", Integer.valueOf(countdownSeconds)),
                0);
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        PendingTask readyTask = null;
        synchronized (this) {
            if (pendingTask == null) {
                return;
            }
            pendingTask.ticksRemaining--;
            if (pendingTask.ticksRemaining <= 0) {
                readyTask = pendingTask;
                pendingTask = null;
            }
        }

        if (readyTask != null) {
            String prefix = EasyRollbackConfig.get().getNotifyPrefix();
            RollbackResult result = EasyRollbackMod.getBackend().executeRollback(readyTask.request);
            ServerChatHelper.broadcast(prefix, result.getMessage());
            if (readyTask.requester != null && readyTask.requester.connection != null) {
                NetworkHandler.INSTANCE.sendTo(new S2CRollbackResultPacket(result), readyTask.requester);
            }
        }
    }

    private static String formatCountdownMessage(String template, int seconds) {
        if (template.contains("%d")) {
            try {
                return String.format(template, Integer.valueOf(seconds));
            } catch (Exception ignored) {
                return template.replace("%d", Integer.toString(seconds));
            }
        }
        return template;
    }
}
