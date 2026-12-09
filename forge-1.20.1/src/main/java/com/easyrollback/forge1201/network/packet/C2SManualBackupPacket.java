package com.easyrollback.forge1201.network.packet;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1201.EasyRollbackMod;
import com.easyrollback.forge1201.network.NetworkHandler;
import com.easyrollback.forge1201.rollback.PermissionManager;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public class C2SManualBackupPacket {

    private final int dimensionId;
    private final String note;
    private final boolean partialChunks;
    private final int minChunkX;
    private final int maxChunkX;
    private final int minChunkZ;
    private final int maxChunkZ;

    public C2SManualBackupPacket(int dimensionId, String note) {
        this(dimensionId, false, 0, 0, 0, 0, note);
    }

    public C2SManualBackupPacket(
            int dimensionId, int minChunkX, int maxChunkX, int minChunkZ, int maxChunkZ, String note) {
        this(dimensionId, true, minChunkX, maxChunkX, minChunkZ, maxChunkZ, note);
    }

    private C2SManualBackupPacket(
            int dimensionId, boolean partialChunks,
            int minChunkX, int maxChunkX, int minChunkZ, int maxChunkZ, String note) {
        this.dimensionId = dimensionId;
        this.partialChunks = partialChunks;
        this.minChunkX = minChunkX;
        this.maxChunkX = maxChunkX;
        this.minChunkZ = minChunkZ;
        this.maxChunkZ = maxChunkZ;
        this.note = note != null ? note : "";
    }

    public static void encode(C2SManualBackupPacket msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.dimensionId);
        buf.writeUtf(msg.note, 32767);
        buf.writeBoolean(msg.partialChunks);
        buf.writeInt(msg.minChunkX);
        buf.writeInt(msg.maxChunkX);
        buf.writeInt(msg.minChunkZ);
        buf.writeInt(msg.maxChunkZ);
    }

    public static C2SManualBackupPacket decode(FriendlyByteBuf buf) {
        int dimId = buf.readInt();
        String note = buf.readUtf(32767);
        boolean partial = buf.readBoolean();
        int minCx = buf.readInt();
        int maxCx = buf.readInt();
        int minCz = buf.readInt();
        int maxCz = buf.readInt();
        return new C2SManualBackupPacket(dimId, partial, minCx, maxCx, minCz, maxCz, note);
    }

    public static void handle(C2SManualBackupPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        ServerPlayer player = c.getSender();
        if (player != null) {
            if (!PermissionManager.hasBackupPermission(player)) {
                NetworkHandler.sendToPlayer(
                        new S2CRollbackResultPacket(RollbackResult.fail(
                                LangText.of("easyrollback.err.no_permission"))),
                        player);
                c.setPacketHandled(true);
                return;
            }
            BackupMetadata created = msg.partialChunks
                    ? EasyRollbackMod.getBackend().createPartialChunkBackup(
                            msg.dimensionId, msg.minChunkX, msg.maxChunkX,
                            msg.minChunkZ, msg.maxChunkZ, msg.note)
                    : EasyRollbackMod.getBackend().createManualBackup(msg.dimensionId, msg.note);
            if (created == null) {
                NetworkHandler.sendToPlayer(
                        new S2CRollbackResultPacket(RollbackResult.fail(
                                LangText.of("easyrollback.err.backup_failed"))),
                        player);
                c.setPacketHandled(true);
                return;
            }
            List<BackupMetadata> updatedList = EasyRollbackMod.getBackend().listAllBackups();
            NetworkHandler.sendToPlayer(
                    new S2CBackupListPacket(BackupMetadata.WHOLE_WORLD_DIM_ID, updatedList), player);

            String okMsg = LangText.of(
                    "easyrollback.ok.manual_backup",
                    created.getBackupId(),
                    Integer.valueOf(created.getCoveredMcaFiles().size()),
                    formatSize(created.getSizeBytes()));
            NetworkHandler.sendToPlayer(new S2CRollbackResultPacket(RollbackResult.ok(okMsg, 0)), player);
        }
        c.setPacketHandled(true);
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
