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
 * Client -> Server request to rename a manual backup's display name.
 */
public class C2SRenameBackupPacket implements IMessage {

    private int dimensionId;
    private String backupId = "";
    private String newName = "";

    public C2SRenameBackupPacket() {
    }

    public C2SRenameBackupPacket(int dimensionId, String backupId, String newName) {
        this.dimensionId = dimensionId;
        this.backupId = backupId != null ? backupId : "";
        this.newName = newName != null ? newName : "";
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.dimensionId = buf.readInt();
        this.backupId = ByteBufUtils.readUTF8String(buf);
        this.newName = ByteBufUtils.readUTF8String(buf);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(dimensionId);
        ByteBufUtils.writeUTF8String(buf, backupId);
        ByteBufUtils.writeUTF8String(buf, newName);
    }

    public static class Handler implements IMessageHandler<C2SRenameBackupPacket, IMessage> {

        @Override
        public IMessage onMessage(final C2SRenameBackupPacket message, final MessageContext ctx) {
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

                    RollbackResult result = EasyRollbackMod.getBackend().renameBackup(
                            message.dimensionId,
                            message.backupId,
                            message.newName);
                    if (result.isSuccess()) {
                        List<BackupMetadata> updatedList = EasyRollbackMod.getBackend().listBackups(message.dimensionId);
                        NetworkHandler.INSTANCE.sendTo(
                                new S2CBackupListPacket(message.dimensionId, updatedList),
                                player);
                    }
                    NetworkHandler.INSTANCE.sendTo(new S2CRollbackResultPacket(result), player);
                }
            });
            return null;
        }
    }
}
