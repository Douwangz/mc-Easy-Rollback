package com.easyrollback.fabric1201.network;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.core.model.RollbackRequest;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.fabric1201.EasyRollbackFabricMod;
import com.easyrollback.fabric1201.config.EasyRollbackConfig;
import com.easyrollback.fabric1201.rollback.PendingRollbackScheduler;
import com.easyrollback.fabric1201.rollback.PermissionManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public final class NetworkHandler {

    public static final ResourceLocation ID_REQ_LIST = new ResourceLocation(EasyRollbackFabricMod.MODID, "req_list");
    public static final ResourceLocation ID_BACKUP_LIST = new ResourceLocation(EasyRollbackFabricMod.MODID, "backup_list");
    public static final ResourceLocation ID_EXEC_ROLLBACK = new ResourceLocation(EasyRollbackFabricMod.MODID, "exec_rollback");
    public static final ResourceLocation ID_ROLLBACK_RESULT = new ResourceLocation(EasyRollbackFabricMod.MODID, "rollback_result");
    public static final ResourceLocation ID_MANUAL_BACKUP = new ResourceLocation(EasyRollbackFabricMod.MODID, "manual_backup");
    public static final ResourceLocation ID_RENAME_BACKUP = new ResourceLocation(EasyRollbackFabricMod.MODID, "rename_backup");
    public static final ResourceLocation ID_DELETE_BACKUP = new ResourceLocation(EasyRollbackFabricMod.MODID, "delete_backup");
    public static final ResourceLocation ID_BATCH_DELETE = new ResourceLocation(EasyRollbackFabricMod.MODID, "batch_delete");
    public static final ResourceLocation ID_REQ_AUTO_CFG = new ResourceLocation(EasyRollbackFabricMod.MODID, "req_auto_cfg");
    public static final ResourceLocation ID_AUTO_CFG = new ResourceLocation(EasyRollbackFabricMod.MODID, "auto_cfg");
    public static final ResourceLocation ID_UPDATE_AUTO_CFG = new ResourceLocation(EasyRollbackFabricMod.MODID, "update_auto_cfg");
    public static final ResourceLocation ID_REQ_PERMS = new ResourceLocation(EasyRollbackFabricMod.MODID, "req_perms");
    public static final ResourceLocation ID_PERM_LIST = new ResourceLocation(EasyRollbackFabricMod.MODID, "perm_list");
    public static final ResourceLocation ID_MOD_PERM = new ResourceLocation(EasyRollbackFabricMod.MODID, "mod_perm");

    private NetworkHandler() {
    }

    public static void registerServerReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(ID_REQ_LIST, (server, player, handler, buf, sender) -> {
            int dimId = buf.readInt();
            boolean allDims = buf.readBoolean();
            server.execute(() -> {
                List<BackupMetadata> list = allDims
                        ? EasyRollbackFabricMod.getBackend().listAllBackups()
                        : EasyRollbackFabricMod.getBackend().listBackups(dimId);
                sendBackupList(player, dimId, list);
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(ID_MANUAL_BACKUP, (server, player, handler, buf, sender) -> {
            int dimId = buf.readInt();
            String note = buf.readUtf(32767);
            boolean partial = buf.readBoolean();
            int minCx = buf.readInt();
            int maxCx = buf.readInt();
            int minCz = buf.readInt();
            int maxCz = buf.readInt();
            server.execute(() -> {
                if (!PermissionManager.hasBackupPermission(player)) {
                    sendRollbackResult(player, RollbackResult.fail(LangText.of("easyrollback.err.no_permission")));
                    return;
                }
                BackupMetadata created = partial
                        ? EasyRollbackFabricMod.getBackend().createPartialChunkBackup(dimId, minCx, maxCx, minCz, maxCz, note)
                        : EasyRollbackFabricMod.getBackend().createManualBackup(dimId, note);
                if (created == null) {
                    sendRollbackResult(player, RollbackResult.fail(LangText.of("easyrollback.err.backup_failed")));
                    return;
                }
                sendBackupList(player, BackupMetadata.WHOLE_WORLD_DIM_ID, EasyRollbackFabricMod.getBackend().listAllBackups());
                String okMsg = LangText.of(
                        "easyrollback.ok.manual_backup",
                        created.getBackupId(),
                        Integer.valueOf(created.getCoveredMcaFiles().size()),
                        formatSize(created.getSizeBytes()));
                sendRollbackResult(player, RollbackResult.ok(okMsg, 0));
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(ID_EXEC_ROLLBACK, (server, player, handler, buf, sender) -> {
            RollbackRequest req = new RollbackRequest(
                    buf.readUtf(32767), buf.readInt(),
                    buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(),
                    buf.readBoolean());
            server.execute(() -> {
                if (!PermissionManager.hasBackupPermission(player)) {
                    sendRollbackResult(player, RollbackResult.fail(LangText.of("easyrollback.err.no_permission")));
                    return;
                }
                RollbackResult result = PendingRollbackScheduler.INSTANCE.scheduleRollback(player, req);
                sendRollbackResult(player, result);
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(ID_RENAME_BACKUP, (server, player, handler, buf, sender) -> {
            int dimId = buf.readInt();
            String backupId = buf.readUtf(32767);
            String newName = buf.readUtf(32767);
            server.execute(() -> {
                if (!PermissionManager.hasBackupPermission(player)) {
                    sendRollbackResult(player, RollbackResult.fail(LangText.of("easyrollback.err.no_permission")));
                    return;
                }
                RollbackResult result = EasyRollbackFabricMod.getBackend().renameBackup(dimId, backupId, newName);
                sendRollbackResult(player, result);
                if (result.isSuccess()) {
                    sendBackupList(player, BackupMetadata.WHOLE_WORLD_DIM_ID, EasyRollbackFabricMod.getBackend().listAllBackups());
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(ID_DELETE_BACKUP, (server, player, handler, buf, sender) -> {
            String backupId = buf.readUtf(32767);
            server.execute(() -> {
                if (!PermissionManager.hasBackupPermission(player)) {
                    sendRollbackResult(player, RollbackResult.fail(LangText.of("easyrollback.err.no_permission")));
                    return;
                }
                RollbackResult result = EasyRollbackFabricMod.getBackend().deleteBackup(backupId);
                sendRollbackResult(player, result);
                if (result.isSuccess()) {
                    sendBackupList(player, BackupMetadata.WHOLE_WORLD_DIM_ID, EasyRollbackFabricMod.getBackend().listAllBackups());
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(ID_BATCH_DELETE, (server, player, handler, buf, sender) -> {
            int count = buf.readInt();
            List<String> ids = new ArrayList<String>(Math.max(0, count));
            for (int i = 0; i < count; i++) {
                ids.add(buf.readUtf(32767));
            }
            server.execute(() -> {
                if (!PermissionManager.hasBackupPermission(player)) {
                    sendRollbackResult(player, RollbackResult.fail(LangText.of("easyrollback.err.no_permission")));
                    return;
                }
                RollbackResult result = EasyRollbackFabricMod.getBackend().deleteBackups(ids);
                sendRollbackResult(player, result);
                if (result.isSuccess()) {
                    sendBackupList(player, BackupMetadata.WHOLE_WORLD_DIM_ID, EasyRollbackFabricMod.getBackend().listAllBackups());
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(ID_REQ_AUTO_CFG, (server, player, handler, buf, sender) ->
                server.execute(() -> sendAutoConfig(player, EasyRollbackConfig.get())));

        ServerPlayNetworking.registerGlobalReceiver(ID_UPDATE_AUTO_CFG, (server, player, handler, buf, sender) -> {
            AutoBackupConfig next = new AutoBackupConfig(
                    buf.readBoolean(), buf.readInt(), buf.readInt(), buf.readInt(),
                    buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                    buf.readUtf(32767), buf.readUtf(32767));
            server.execute(() -> {
                if (!PermissionManager.hasBackupPermission(player)) {
                    sendRollbackResult(player, RollbackResult.fail(LangText.of("easyrollback.err.no_permission")));
                    return;
                }
                AutoBackupConfig saved = EasyRollbackConfig.updateAndSave(next);
                sendAutoConfig(player, saved);
                String stateMsg = LangText.of(saved.isEnabled()
                        ? "easyrollback.ok.config_state_on"
                        : "easyrollback.ok.config_state_off");
                sendRollbackResult(player, RollbackResult.ok(
                        LangText.of("easyrollback.ok.config_saved",
                                stateMsg,
                                Integer.valueOf(saved.getIntervalMinutes()),
                                Integer.valueOf(saved.getMaxBackupsPerDimension()),
                                Integer.valueOf(saved.getMaxStorageMBPerDimension())),
                        0));
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(ID_REQ_PERMS, (server, player, handler, buf, sender) ->
                server.execute(() -> {
                    boolean owner = PermissionManager.isOwner(player);
                    List<PlayerPermissionEntry> list = owner
                            ? PermissionManager.buildPermissionListForOwner(player)
                            : Collections.<PlayerPermissionEntry>emptyList();
                    sendPermissionList(player, owner, list);
                }));

        ServerPlayNetworking.registerGlobalReceiver(ID_MOD_PERM, (server, player, handler, buf, sender) -> {
            String uuid = buf.readUtf(32767);
            String name = buf.readUtf(32767);
            boolean grant = buf.readBoolean();
            server.execute(() -> {
                RollbackResult result = PermissionManager.modifyPermission(player, uuid, name, grant);
                boolean owner = PermissionManager.isOwner(player);
                List<PlayerPermissionEntry> list = owner
                        ? PermissionManager.buildPermissionListForOwner(player)
                        : Collections.<PlayerPermissionEntry>emptyList();
                sendPermissionList(player, owner, list);
                sendRollbackResult(player, result);
            });
        });
    }

    public static void sendBackupList(ServerPlayer player, int dimensionId, List<BackupMetadata> backups) {
        if (player == null) {
            return;
        }
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeInt(dimensionId);
        buf.writeInt(backups.size());
        for (BackupMetadata meta : backups) {
            buf.writeInt(meta.getFormatVersion());
            buf.writeUtf(meta.getBackupId(), 32767);
            buf.writeLong(meta.getTimestamp());
            buf.writeInt(meta.getDimensionId());
            buf.writeUtf(meta.getNote(), 32767);
            buf.writeBoolean(meta.isAutoBackup());
            buf.writeLong(meta.getSizeBytes());
            buf.writeBoolean(meta.isWholeWorld());
            buf.writeBoolean(meta.isPartialChunks());
            buf.writeInt(meta.getMinChunkX());
            buf.writeInt(meta.getMaxChunkX());
            buf.writeInt(meta.getMinChunkZ());
            buf.writeInt(meta.getMaxChunkZ());

            List<String> mcaFiles = meta.getCoveredMcaFiles();
            buf.writeInt(mcaFiles.size());
            for (String mca : mcaFiles) {
                buf.writeUtf(mca, 32767);
            }
        }
        ServerPlayNetworking.send(player, ID_BACKUP_LIST, buf);
    }

    public static void sendRollbackResult(ServerPlayer player, RollbackResult result) {
        if (player == null) {
            return;
        }
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(result != null && result.isSuccess());
        buf.writeUtf(result != null ? result.getMessage() : "", 32767);
        buf.writeInt(result != null ? result.getAffectedChunks() : 0);
        ServerPlayNetworking.send(player, ID_ROLLBACK_RESULT, buf);
    }

    public static void sendAutoConfig(ServerPlayer player, AutoBackupConfig cfg) {
        if (player == null) {
            return;
        }
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(cfg.isEnabled());
        buf.writeInt(cfg.getIntervalMinutes());
        buf.writeInt(cfg.getMaxBackupsPerDimension());
        buf.writeInt(cfg.getMaxStorageMBPerDimension());
        buf.writeBoolean(cfg.isProtectManualBackups());
        buf.writeBoolean(cfg.isBackupOnlyWhenPlayersOnline());
        buf.writeBoolean(cfg.isNotifyInChat());
        buf.writeUtf(cfg.getNotifyPrefix(), 32767);
        buf.writeUtf(cfg.getNotifyMessage(), 32767);
        ServerPlayNetworking.send(player, ID_AUTO_CFG, buf);
    }

    public static void sendPermissionList(ServerPlayer player, boolean isOwner, List<PlayerPermissionEntry> entries) {
        if (player == null) {
            return;
        }
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(isOwner);
        buf.writeInt(entries.size());
        for (PlayerPermissionEntry e : entries) {
            buf.writeUtf(e.getUuid(), 32767);
            buf.writeUtf(e.getPlayerName(), 32767);
            buf.writeBoolean(e.isAuthorized());
            buf.writeBoolean(e.isOnline());
        }
        ServerPlayNetworking.send(player, ID_PERM_LIST, buf);
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024L) {
            return String.format("%.1f KB", Double.valueOf(bytes / 1024.0));
        }
        return String.format("%.2f MB", Double.valueOf(bytes / (1024.0 * 1024.0)));
    }
}
