package com.easyrollback.fabric1201.client;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.BackupScope;
import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.core.model.RollbackRequest;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.fabric1201.network.NetworkHandler;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.FriendlyByteBuf;

public final class ClientNetworkHandler {

    private ClientNetworkHandler() {
    }

    public static void registerClientReceivers() {
        ClientPlayNetworking.registerGlobalReceiver(NetworkHandler.ID_BACKUP_LIST, (client, handler, buf, sender) -> {
            int dimensionId = buf.readInt();
            int count = buf.readInt();
            List<BackupMetadata> loaded = new ArrayList<BackupMetadata>(Math.max(0, count));
            for (int i = 0; i < count; i++) {
                int formatVersion = buf.readInt();
                String backupId = buf.readUtf(32767);
                long timestamp = buf.readLong();
                int dimId = buf.readInt();
                String note = buf.readUtf(32767);
                boolean autoBackup = buf.readBoolean();
                long sizeBytes = buf.readLong();
                boolean wholeWorld = buf.readBoolean();
                boolean partialChunks = buf.readBoolean();
                int minCx = buf.readInt();
                int maxCx = buf.readInt();
                int minCz = buf.readInt();
                int maxCz = buf.readInt();

                int mcaCount = buf.readInt();
                List<String> mcaFiles = new ArrayList<String>(Math.max(0, mcaCount));
                for (int j = 0; j < mcaCount; j++) {
                    mcaFiles.add(buf.readUtf(32767));
                }
                BackupScope scope = partialChunks
                        ? BackupScope.PARTIAL_CHUNKS
                        : (wholeWorld ? BackupScope.WHOLE_WORLD : BackupScope.PER_DIMENSION);
                loaded.add(new BackupMetadata(
                        formatVersion, backupId, timestamp, dimId, mcaFiles,
                        note, autoBackup, sizeBytes, scope, minCx, maxCx, minCz, maxCz));
            }
            client.execute(() -> {
                Screen screen = client.screen;
                if (screen instanceof GuiRollbackPanel) {
                    ((GuiRollbackPanel) screen).onBackupListReceived(dimensionId, loaded);
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(NetworkHandler.ID_ROLLBACK_RESULT, (client, handler, buf, sender) -> {
            boolean success = buf.readBoolean();
            String message = buf.readUtf(32767);
            int chunks = buf.readInt();
            RollbackResult res = success ? RollbackResult.ok(message, chunks) : RollbackResult.fail(message);
            client.execute(() -> {
                Screen screen = client.screen;
                if (screen instanceof GuiRollbackPanel) {
                    ((GuiRollbackPanel) screen).onRollbackResultReceived(res);
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(NetworkHandler.ID_AUTO_CFG, (client, handler, buf, sender) -> {
            AutoBackupConfig cfg = new AutoBackupConfig(
                    buf.readBoolean(), buf.readInt(), buf.readInt(), buf.readInt(),
                    buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                    buf.readUtf(32767), buf.readUtf(32767));
            client.execute(() -> {
                Screen screen = client.screen;
                if (screen instanceof GuiAutoBackupSettingsScreen) {
                    ((GuiAutoBackupSettingsScreen) screen).onConfigReceived(cfg);
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(NetworkHandler.ID_PERM_LIST, (client, handler, buf, sender) -> {
            boolean isOwner = buf.readBoolean();
            int count = buf.readInt();
            List<PlayerPermissionEntry> loaded = new ArrayList<PlayerPermissionEntry>(Math.max(0, count));
            for (int i = 0; i < count; i++) {
                loaded.add(new PlayerPermissionEntry(
                        buf.readUtf(32767), buf.readUtf(32767), buf.readBoolean(), buf.readBoolean()));
            }
            client.execute(() -> {
                Screen screen = client.screen;
                if (screen instanceof GuiPermissionScreen) {
                    ((GuiPermissionScreen) screen).onPermissionsReceived(isOwner, loaded);
                }
            });
        });
    }

    public static void sendRequestBackupList(int dimId, boolean allDims) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeInt(dimId);
        buf.writeBoolean(allDims);
        ClientPlayNetworking.send(NetworkHandler.ID_REQ_LIST, buf);
    }

    public static void sendManualWholeWorldBackup(String note) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeInt(BackupMetadata.WHOLE_WORLD_DIM_ID);
        buf.writeUtf(note != null ? note : "", 32767);
        buf.writeBoolean(false);
        buf.writeInt(0);
        buf.writeInt(0);
        buf.writeInt(0);
        buf.writeInt(0);
        ClientPlayNetworking.send(NetworkHandler.ID_MANUAL_BACKUP, buf);
    }

    public static void sendManualPartialBackup(int dimId, int minCx, int maxCx, int minCz, int maxCz, String note) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeInt(dimId);
        buf.writeUtf(note != null ? note : "", 32767);
        buf.writeBoolean(true);
        buf.writeInt(minCx);
        buf.writeInt(maxCx);
        buf.writeInt(minCz);
        buf.writeInt(maxCz);
        ClientPlayNetworking.send(NetworkHandler.ID_MANUAL_BACKUP, buf);
    }

    public static void sendExecuteRollback(RollbackRequest req) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(req != null ? req.getBackupId() : "", 32767);
        buf.writeInt(req != null ? req.getDimensionId() : 0);
        buf.writeInt(req != null ? req.getMinChunkX() : 0);
        buf.writeInt(req != null ? req.getMaxChunkX() : 0);
        buf.writeInt(req != null ? req.getMinChunkZ() : 0);
        buf.writeInt(req != null ? req.getMaxChunkZ() : 0);
        buf.writeBoolean(req != null && req.isFullDimension());
        ClientPlayNetworking.send(NetworkHandler.ID_EXEC_ROLLBACK, buf);
    }

    public static void sendRenameBackup(int dimId, String backupId, String newName) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeInt(dimId);
        buf.writeUtf(backupId != null ? backupId : "", 32767);
        buf.writeUtf(newName != null ? newName : "", 32767);
        ClientPlayNetworking.send(NetworkHandler.ID_RENAME_BACKUP, buf);
    }

    public static void sendDeleteBackup(String backupId) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(backupId != null ? backupId : "", 32767);
        ClientPlayNetworking.send(NetworkHandler.ID_DELETE_BACKUP, buf);
    }

    public static void sendBatchDeleteBackups(List<String> ids) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeInt(ids.size());
        for (String id : ids) {
            buf.writeUtf(id != null ? id : "", 32767);
        }
        ClientPlayNetworking.send(NetworkHandler.ID_BATCH_DELETE, buf);
    }

    public static void sendRequestAutoConfig() {
        ClientPlayNetworking.send(NetworkHandler.ID_REQ_AUTO_CFG, PacketByteBufs.create());
    }

    public static void sendUpdateAutoConfig(AutoBackupConfig cfg) {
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
        ClientPlayNetworking.send(NetworkHandler.ID_UPDATE_AUTO_CFG, buf);
    }

    public static void sendRequestPermissions() {
        ClientPlayNetworking.send(NetworkHandler.ID_REQ_PERMS, PacketByteBufs.create());
    }

    public static void sendModifyPermission(String uuid, String name, boolean grant) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(uuid != null ? uuid : "", 32767);
        buf.writeUtf(name != null ? name : "", 32767);
        buf.writeBoolean(grant);
        ClientPlayNetworking.send(NetworkHandler.ID_MOD_PERM, buf);
    }
}
