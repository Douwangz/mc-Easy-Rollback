package com.easyrollback.forge1710.network.packet;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1710.EasyRollbackMod;
import com.easyrollback.forge1710.network.MainThreadScheduler;
import com.easyrollback.forge1710.network.NetworkHandler;
import com.easyrollback.forge1710.rollback.PermissionManager;
import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.entity.player.EntityPlayerMP;

/**
 * Client -> Server request to trigger a manual differential MCA backup.
 */
public class C2SManualBackupPacket implements IMessage {

    private int dimensionId;
    private String note = "";
    private boolean partialChunks = false;
    private int minChunkX;
    private int maxChunkX;
    private int minChunkZ;
    private int maxChunkZ;

    public C2SManualBackupPacket() {
    }

    public C2SManualBackupPacket(int dimensionId, String note) {
        this.dimensionId = dimensionId;
        this.note = note != null ? note : "";
    }

    public C2SManualBackupPacket(
            int dimensionId,
            int minChunkX,
            int maxChunkX,
            int minChunkZ,
            int maxChunkZ,
            String note) {
        this.dimensionId = dimensionId;
        this.partialChunks = true;
        this.minChunkX = minChunkX;
        this.maxChunkX = maxChunkX;
        this.minChunkZ = minChunkZ;
        this.maxChunkZ = maxChunkZ;
        this.note = note != null ? note : "";
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.dimensionId = buf.readInt();
        this.note = ByteBufUtils.readUTF8String(buf);
        this.partialChunks = buf.readBoolean();
        this.minChunkX = buf.readInt();
        this.maxChunkX = buf.readInt();
        this.minChunkZ = buf.readInt();
        this.maxChunkZ = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(dimensionId);
        ByteBufUtils.writeUTF8String(buf, note);
        buf.writeBoolean(partialChunks);
        buf.writeInt(minChunkX);
        buf.writeInt(maxChunkX);
        buf.writeInt(minChunkZ);
        buf.writeInt(maxChunkZ);
    }

    public static class Handler implements IMessageHandler<C2SManualBackupPacket, IMessage> {

        @Override
        public IMessage onMessage(final C2SManualBackupPacket message, final MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            MainThreadScheduler.scheduleServer(new Runnable() {
                @Override
                public void run() {
                    if (player == null) {
                        return;
                    }
                    if (!PermissionManager.hasBackupPermission(player)) {
                        NetworkHandler.INSTANCE.sendTo(
                                new S2CRollbackResultPacket(RollbackResult.fail(
                                        LangText.of("easyrollback.err.no_permission"))),
                                player);
                        return;
                    }

                    BackupMetadata created = message.partialChunks
                            ? EasyRollbackMod.getBackend().createPartialChunkBackup(
                                    message.dimensionId,
                                    message.minChunkX,
                                    message.maxChunkX,
                                    message.minChunkZ,
                                    message.maxChunkZ,
                                    message.note)
                            : EasyRollbackMod.getBackend().createManualBackup(
                                    message.dimensionId,
                                    message.note);
                    if (created == null) {
                        NetworkHandler.INSTANCE.sendTo(
                                new S2CRollbackResultPacket(RollbackResult.fail(
                                        LangText.of("easyrollback.err.backup_failed"))),
                                player);
                        return;
                    }

                    List<BackupMetadata> updatedList = EasyRollbackMod.getBackend().listAllBackups();
                    NetworkHandler.INSTANCE.sendTo(
                            new S2CBackupListPacket(BackupMetadata.WHOLE_WORLD_DIM_ID, updatedList),
                            player);

                    String msg = LangText.of(
                            "easyrollback.ok.manual_backup",
                            created.getBackupId(),
                            Integer.valueOf(created.getCoveredMcaFiles().size()),
                            formatSize(created.getSizeBytes()));
                    NetworkHandler.INSTANCE.sendTo(
                            new S2CRollbackResultPacket(RollbackResult.ok(msg, 0)),
                            player);
                }
            });
            return null;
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
}
