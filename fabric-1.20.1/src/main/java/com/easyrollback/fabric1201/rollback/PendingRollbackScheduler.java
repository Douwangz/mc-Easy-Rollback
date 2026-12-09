package com.easyrollback.fabric1201.rollback;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.RollbackRequest;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.fabric1201.EasyRollbackFabricMod;
import com.easyrollback.fabric1201.config.EasyRollbackConfig;
import com.easyrollback.fabric1201.network.NetworkHandler;
import com.easyrollback.fabric1201.util.ServerChatHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class PendingRollbackScheduler {

    public static final PendingRollbackScheduler INSTANCE = new PendingRollbackScheduler();

    private static final class PendingTask {
        final ServerPlayer requester;
        final RollbackRequest request;
        int ticksRemaining;

        PendingTask(ServerPlayer requester, RollbackRequest request, int ticksRemaining) {
            this.requester = requester;
            this.request = request;
            this.ticksRemaining = ticksRemaining;
        }
    }

    private PendingTask pendingTask = null;

    private PendingRollbackScheduler() {
    }

    public synchronized RollbackResult scheduleRollback(ServerPlayer requester, RollbackRequest request) {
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
            RollbackResult result = EasyRollbackFabricMod.getBackend().executeRollback(request);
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

    public void onServerTick(MinecraftServer server) {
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
            RollbackResult result = EasyRollbackFabricMod.getBackend().executeRollback(readyTask.request);
            ServerChatHelper.broadcast(prefix, result.getMessage());
            if (readyTask.requester != null && readyTask.requester.connection != null) {
                NetworkHandler.sendRollbackResult(readyTask.requester, result);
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
