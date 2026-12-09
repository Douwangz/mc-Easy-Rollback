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

public class C2SDeleteBackupPacket implements IMessage {

    private String backupId = "";

    public C2SDeleteBackupPacket() {
    }

    public C2SDeleteBackupPacket(String backupId) {
        this.backupId = backupId != null ? backupId : "";
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.backupId = ByteBufUtils.readUTF8String(buf);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, backupId);
    }

    public static class Handler implements IMessageHandler<C2SDeleteBackupPacket, IMessage> {

        @Override
        public IMessage onMessage(final C2SDeleteBackupPacket message, MessageContext ctx) {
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
                    RollbackResult result = EasyRollbackMod.getBackend().deleteBackup(message.backupId);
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
