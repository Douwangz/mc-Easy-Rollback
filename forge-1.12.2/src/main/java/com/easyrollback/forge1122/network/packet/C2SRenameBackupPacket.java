package com.easyrollback.forge1122.network.packet;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1122.EasyRollbackMod;
import com.easyrollback.forge1122.network.NetworkHandler;
import com.easyrollback.forge1122.rollback.PermissionManager;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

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
        public IMessage onMessage(final C2SRenameBackupPacket message, MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().player;
            if (player == null) {
                return null;
            }
            player.getServerWorld().addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    if (!PermissionManager.hasBackupPermission(player)) {
                        NetworkHandler.INSTANCE.sendTo(
                                new S2CRollbackResultPacket(RollbackResult.fail(
                                        LangText.of("easyrollback.err.no_permission"))),
                                player);
                        return;
                    }
                    RollbackResult result = EasyRollbackMod.getBackend().renameBackup(
                            message.dimensionId, message.backupId, message.newName);
                    NetworkHandler.INSTANCE.sendTo(new S2CRollbackResultPacket(result), player);
                    if (result.isSuccess()) {
                        List<BackupMetadata> list = EasyRollbackMod.getBackend().listAllBackups();
                        NetworkHandler.INSTANCE.sendTo(
                                new S2CBackupListPacket(BackupMetadata.WHOLE_WORLD_DIM_ID, list),
                                player);
                    }
                }
            });
            return null;
        }
    }
}
